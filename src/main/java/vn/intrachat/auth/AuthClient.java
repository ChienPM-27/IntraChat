package vn.intrachat.auth;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
public final class AuthClient implements AutoCloseable {
    public record Account(UUID id,String username,String displayName){}
    public record User(UUID id,String username,String displayName,boolean online,String ip,int port){
        @Override public String toString(){return displayName+" (@"+username+") - "+(online?"Online":"Offline");}
    }
    private final String host;private final int port;
    private volatile String token,peerKey,localIp;
    private volatile Account account;
    private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"auth-heartbeat");t.setDaemon(true);return t;});
    private volatile List<User> directory=List.of();
    private volatile boolean closed;
    public AuthClient(String host,int port){this.host=host;this.port=port;}
    public JsonNode request(ObjectNode node)throws IOException{
        try(Socket s=new Socket()){
            s.connect(new InetSocketAddress(host,port),3000);localIp=s.getLocalAddress().getHostAddress();s.setSoTimeout(5000);
            AuthProtocol.write(s.getOutputStream(),node);
            JsonNode response=AuthProtocol.read(s.getInputStream());
            if(!response.path("success").asBoolean())throw new IOException(response.path("code").asText("SERVER_ERROR"));
            return response;
        }
    }
    public void register(String username,String name,String password)throws IOException{request(AuthProtocol.message("REGISTER").put("username",username).put("displayName",name).put("password",password));}
    public Account login(String username,String password)throws IOException{
        JsonNode r=request(AuthProtocol.message("LOGIN").put("username",username).put("password",password));
        token=r.path("token").asText();peerKey=r.path("peerKey").asText();
        account=new Account(UUID.fromString(r.path("userId").asText()),r.path("username").asText(),r.path("displayName").asText());return account;
    }
    public Account account(){return account;}
    public String peerKey(){return peerKey;}
    public String localIp(){return localIp;}
    private ObjectNode authorized(String type)throws IOException{
        String t=token;if(t==null)throw new IOException("UNAUTHORIZED");return AuthProtocol.message(type).put("token",t);
    }
    public void endpoint(String ip,int port)throws IOException{request(authorized("ENDPOINT").put("ip",ip).put("port",port));}
    public boolean verify(UUID id,String key){
        if(key==null)return false;
        try{return request(authorized("VERIFY_PEER").put("userId",id.toString()).put("peerKey",key)).path("valid").asBoolean();}
        catch(IOException ex){return false;}
    }
    public List<User> refresh()throws IOException{
        List<User> result=new ArrayList<>();
        for(JsonNode u:request(authorized("HEARTBEAT")).path("users"))result.add(new User(UUID.fromString(u.path("userId").asText()),u.path("username").asText(),u.path("displayName").asText(),u.path("online").asBoolean(),u.path("ip").asText(""),u.path("port").asInt()));
        directory=List.copyOf(result);return directory;
    }
    public List<User> users(){return directory;}
    public void start(Consumer<List<User>> update,Consumer<IOException> error){
        timer.scheduleWithFixedDelay(()->{if(!closed)try{update.accept(refresh());}catch(IOException e){error.accept(e);}},0,3,TimeUnit.SECONDS);
    }
    @Override public synchronized void close(){
        if(closed)return;closed=true;timer.shutdownNow();
        try{if(token!=null)request(authorized("LOGOUT"));}catch(IOException ignored){}
        finally{token=null;peerKey=null;directory=List.of();}
    }
}
