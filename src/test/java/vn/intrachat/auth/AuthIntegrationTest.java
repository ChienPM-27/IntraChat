package vn.intrachat.auth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.sql.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import vn.intrachat.application.*;
import vn.intrachat.transport.NetworkConfig;
import static org.junit.jupiter.api.Assertions.*;
class AuthIntegrationTest {
    @TempDir Path temp;
    private AuthClient client(AuthServer server){return new AuthClient("127.0.0.1",server.port());}
    private static void await(BooleanSupplier condition)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){if(condition.getAsBoolean())return;Thread.sleep(20);}
        fail("Timed out");
    }
    @Test void registerLoginLogoutDirectoryAndPersistence()throws Exception{
        Path database=temp.resolve("auth.db");java.util.UUID id;
        try(AuthServer server=new AuthServer(database,0);AuthClient a=client(server);AuthClient b=client(server);AuthClient duplicate=client(server)){
            assertThrows(IOException.class,()->a.register("abc","A","short"));
            a.register("alice","Alice","password123");b.register("bobby","Bob","password456");
            assertThrows(IOException.class,()->a.register("ALICE","Duplicate","password123"));
            assertThrows(IOException.class,()->a.login("alice","incorrect"));
            id=a.login("ALICE","password123").id();
            assertThrows(IOException.class,()->duplicate.login("alice","password123"));
            var before=a.refresh().getFirst();assertFalse(before.online());assertEquals("bobby",before.username());
            var bob=b.login("bobby","password456");b.endpoint("127.0.0.1",51234);
            var online=a.refresh().getFirst();assertTrue(online.online());assertEquals(51234,online.port());
            assertTrue(a.verify(bob.id(),b.peerKey()));assertFalse(a.verify(bob.id(),"wrong"));
            b.close();assertFalse(a.refresh().getFirst().online());
            assertThrows(IOException.class,b::refresh);
            a.close();assertEquals(id,duplicate.login("alice","password123").id());
        }
        try(var db=DriverManager.getConnection("jdbc:sqlite:"+database);var st=db.createStatement();var rs=st.executeQuery("SELECT password_hash FROM users WHERE username='alice'")){
            assertTrue(rs.next());assertNotEquals("password123",rs.getString(1));assertTrue(PasswordHasher.verify("password123",rs.getString(1)));
        }
        try(AuthServer restarted=new AuthServer(database,0);AuthClient a=client(restarted)){
            assertEquals(id,a.login("alice","password123").id());assertFalse(a.refresh().getFirst().online());
        }
    }
    @Test void presenceExpiresAndUnauthenticatedRequestsRejected()throws Exception{
        try(AuthServer server=new AuthServer(temp.resolve("expiry.db"),0,1000);AuthClient a=client(server);AuthClient b=client(server)){
            a.register("alice","Alice","password123");b.register("bobby","Bob","password456");
            assertThrows(IOException.class,a::refresh);a.login("alice","password123");b.login("bobby","password456");
            assertTrue(a.refresh().getFirst().online());
            for(int i=0;i<6;i++){Thread.sleep(250);a.refresh();}
            assertFalse(a.refresh().getFirst().online());assertThrows(IOException.class,b::refresh);
        }
    }
    @Test void authenticatedP2pChatAndRejectLegacyPeer()throws Exception{
        try(AuthServer server=new AuthServer(temp.resolve("p2p.db"),0);AuthClient a=client(server);AuthClient b=client(server)){
            a.register("alice","Alice","password123");b.register("bobby","Bob","password456");
            var aa=a.login("alice","password123");var bb=b.login("bobby","password456");
            var pa=new LocalProfile(aa.id(),aa.displayName(),temp.resolve(aa.id().toString()));
            var pb=new LocalProfile(bb.id(),bb.displayName(),temp.resolve(bb.id().toString()));
            int port;try(ServerSocket reserve=new ServerSocket(0)){port=reserve.getLocalPort();}
            try(LiveChatService sa=new LiveChatService(pa);LiveChatService sb=new LiveChatService(pb);
                LanCoordinator ca=new LanCoordinator(pa,r->CompletableFuture.completedFuture(false),p->{try{sa.attach(p.session(),p.name());}catch(Exception e){throw new RuntimeException(e);}},a);
                LanCoordinator cb=new LanCoordinator(pb,r->CompletableFuture.completedFuture(false),p->{try{sb.attach(p.session(),p.name());}catch(Exception e){throw new RuntimeException(e);}},b);
                LanCoordinator rogue=new LanCoordinator(pb,r->CompletableFuture.completedFuture(true),p->{})){
                NetworkConfig endpoint=new NetworkConfig("127.0.0.1",port);
                ca.startListening(endpoint);a.endpoint(endpoint.ipv4(),endpoint.port());
                assertThrows(ExecutionException.class,()->rogue.connect(endpoint).get(8,TimeUnit.SECONDS));
                var entry=b.refresh().getFirst();assertEquals(aa.id(),entry.id());assertEquals(port,entry.port());
                cb.reconnect(new NetworkConfig(entry.ip(),entry.port()),entry.id()).get(8,TimeUnit.SECONDS);
                await(()->sa.connectedPeers().containsKey(bb.id())&&sb.connectedPeers().containsKey(aa.id()));
                sb.sendText(aa.id(),"Authenticated message").get(8,TimeUnit.SECONDS);
                await(()->sa.transcript(bb.id()).stream().anyMatch(m->m.text().equals("Authenticated message")));
                b.close();assertFalse(a.refresh().getFirst().online());assertFalse(a.verify(bb.id(),b.peerKey()));
            }
        }
    }
}
