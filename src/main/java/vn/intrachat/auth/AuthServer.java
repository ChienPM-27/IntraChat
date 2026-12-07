package vn.intrachat.auth;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import vn.intrachat.transport.NetworkConfig;

/** Learning LAN account server. Sessions are intentionally in RAM and expire after 30 seconds of inactivity. */
public final class AuthServer implements AutoCloseable {
    public static final int DEFAULT_PORT=9090;
    private final Connection db;
    private final ServerSocket listener;
    private final ExecutorService workers=Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String,Session> sessions=new HashMap<>();
    private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final long timeoutMs;
    private record Session(String id,String username,String name,String peerKey,String ip,int port,long lastSeen){}
    public AuthServer(Path path,int port)throws Exception{this(path,port,30000);}
    public AuthServer(Path path,int port,long timeoutMs)throws Exception{
        this.timeoutMs=timeoutMs;
        Files.createDirectories(path.toAbsolutePath().getParent());
        Class.forName("org.sqlite.JDBC");
        db=DriverManager.getConnection("jdbc:sqlite:"+path.toAbsolutePath());
        try(var s=db.createStatement()){s.executeUpdate("CREATE TABLE IF NOT EXISTS users(id TEXT PRIMARY KEY, username TEXT NOT NULL COLLATE NOCASE UNIQUE, display_name TEXT NOT NULL,password_hash TEXT NOT NULL,created_at INTEGER NOT NULL)");}
        listener=new ServerSocket();
        try{listener.bind(new InetSocketAddress(port));}catch(IOException e){db.close();listener.close();throw e;}
        workers.submit(()->{while(!listener.isClosed()){try{Socket s=listener.accept();sockets.add(s);workers.submit(()->handle(s));}catch(IOException|RejectedExecutionException e){break;}}});
    }
    public int port(){return listener.getLocalPort();}
    private void handle(Socket socket){
        try(socket){socket.setSoTimeout(5000);JsonNode request=AuthProtocol.read(socket.getInputStream());
            AuthProtocol.write(socket.getOutputStream(),dispatch(request,socket.getInetAddress().getHostAddress()));
        }catch(Exception ignored){}finally{sockets.remove(socket);}
    }
    private synchronized ObjectNode dispatch(JsonNode r,String ip){
        try{
            long now=System.currentTimeMillis();
            sessions.entrySet().removeIf(e->now-e.getValue().lastSeen()>timeoutMs);
            String type=r.path("type").asText(), username=r.path("username").asText().strip(), password=r.path("password").asText();
            if(type.equals("REGISTER")){
                String name=r.path("displayName").asText().strip();
                if(!username.matches("[a-zA-Z0-9_.-]{4,32}")||name.length()<2||name.length()>50||password.length()<8||password.length()>128)return AuthProtocol.error("INVALID_INPUT");
                try(var q=db.prepareStatement("SELECT id FROM users WHERE username=?")){q.setString(1,username);try(var rs=q.executeQuery()){if(rs.next())return AuthProtocol.error("USERNAME_EXISTS");}}
                try(var q=db.prepareStatement("INSERT INTO users VALUES(?,?,?,?,?)")){
                    q.setString(1,UUID.randomUUID().toString());q.setString(2,username);q.setString(3,name);q.setString(4,PasswordHasher.hash(password));q.setLong(5,now);q.executeUpdate();
                }
                return AuthProtocol.ok();
            }
            if(type.equals("LOGIN")){
                if(password.length()>128)return AuthProtocol.error("INVALID_CREDENTIALS");
                try(var q=db.prepareStatement("SELECT * FROM users WHERE username=?")){
                    q.setString(1,username);try(var rs=q.executeQuery()){
                        if(!rs.next()||!PasswordHasher.verify(password,rs.getString("password_hash")))return AuthProtocol.error("INVALID_CREDENTIALS");
                        String id=rs.getString("id"),name=rs.getString("display_name"),canonical=rs.getString("username");
                        if(sessions.values().stream().anyMatch(s->s.id().equals(id)))return AuthProtocol.error("ALREADY_LOGGED_IN");
                        String token=UUID.randomUUID().toString()+UUID.randomUUID(),key=UUID.randomUUID().toString();
                        sessions.put(token,new Session(id,canonical,name,key,ip,0,now));
                        return AuthProtocol.ok().put("userId",id).put("username",canonical).put("displayName",name).put("token",token).put("peerKey",key);
                    }
                }
            }
            String token=r.path("token").asText();Session s=sessions.get(token);
            if(s==null)return AuthProtocol.error("UNAUTHORIZED");
            if(type.equals("LOGOUT")){sessions.remove(token);return AuthProtocol.ok();}
            sessions.put(token,new Session(s.id(),s.username(),s.name(),s.peerKey(),s.ip(),s.port(),now));
            if(type.equals("ENDPOINT")){
                int port=r.path("port").asInt(-1);
                if(port<0||port>65535)return AuthProtocol.error("INVALID_INPUT");
                String address=r.path("ip").asText(ip);
                NetworkConfig.parseIpv4(address);
                sessions.put(token,new Session(s.id(),s.username(),s.name(),s.peerKey(),address,port,now));
                return AuthProtocol.ok();
            }
            if(type.equals("VERIFY_PEER")){
                String id=r.path("userId").asText(),key=r.path("peerKey").asText();
                return AuthProtocol.ok().put("valid",sessions.values().stream().anyMatch(p->p.id().equals(id)&&p.peerKey().equals(key)));
            }
            if(type.equals("HEARTBEAT")||type.equals("LIST")){
                ObjectNode out=AuthProtocol.ok();var list=out.putArray("users");
                try(var q=db.prepareStatement("SELECT id,username,display_name FROM users WHERE id<>? ORDER BY username")){
                    q.setString(1,s.id());try(var rs=q.executeQuery()){while(rs.next()){
                        String id=rs.getString(1);Session peer=sessions.values().stream().filter(p->p.id().equals(id)).findFirst().orElse(null);
                        var u=list.addObject().put("userId",id).put("username",rs.getString(2)).put("displayName",rs.getString(3)).put("online",peer!=null);
                        if(peer!=null&&peer.port()>0)u.put("ip",peer.ip()).put("port",peer.port());
                    }}
                }
                return out;
            }
            return AuthProtocol.error("UNKNOWN_REQUEST");
        }catch(Exception e){return AuthProtocol.error("SERVER_ERROR");}
    }
    @Override public void close(){
        try{listener.close();}catch(IOException ignored){}
        for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
        workers.shutdownNow();
        synchronized(this){sessions.clear();try{db.close();}catch(SQLException ignored){}}
    }
    public static void main(String[] args)throws Exception{
        int port=args.length>0?Integer.parseInt(args[0]):DEFAULT_PORT;
        Path path=Path.of(args.length>1?args[1]:"data/intrachat-server.db");
        try(AuthServer server=new AuthServer(path,port)){
            System.out.println("IntraChat Auth Server listening on "+server.port()+"; DB "+path.toAbsolutePath());
            new CountDownLatch(1).await();
        }
    }
}
