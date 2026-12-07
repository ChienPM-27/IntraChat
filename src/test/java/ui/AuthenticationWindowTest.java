package ui;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import vn.intrachat.auth.*;
import javax.swing.*;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;

class AuthenticationWindowTest {
    @TempDir Path temp;
    private static <T> T edt(Supplier<T> work)throws Exception{
        FutureTask<T> f=new FutureTask<>(work::get);SwingUtilities.invokeAndWait(f);return f.get();
    }
    private static <T> T waitFor(Supplier<T> work)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
        while(System.nanoTime()<end){T value=edt(work);if(value!=null)return value;Thread.sleep(50);}
        throw new AssertionError("Timed out waiting for Swing component");
    }
    private static <T extends Component> java.util.List<T> all(Component c,Class<T> type){
        var out=new ArrayList<T>();if(type.isInstance(c))out.add(type.cast(c));
        if(c instanceof Container container)for(Component child:container.getComponents())out.addAll(all(child,type));
        return out;
    }
    private static Window window(String text){
        for(Window w:Window.getWindows())if(w.isShowing()&&((w instanceof Frame f&&f.getTitle().contains(text))||(w instanceof Dialog d&&d.getTitle().contains(text))))return w;
        return null;
    }
    private static <T extends Component> T named(Component c,Class<T> type,String name){
        return all(c,type).stream().filter(x->name.equals(x.getName())).findFirst().orElseThrow();
    }
    @Test void registrationLoginDirectoryLogout()throws Exception{
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),"Desktop required");
        String previousDir=System.getProperty("intrachat.dataDir"),previousHost=System.getProperty("intrachat.authHost"),previousPort=System.getProperty("intrachat.authPort");
        try(AuthServer server=new AuthServer(temp.resolve("gui.db"),0);AuthClient other=new AuthClient("127.0.0.1",server.port())){
            other.register("otheruser","Other User","password123");
            System.setProperty("intrachat.dataDir",temp.resolve("client").toString());
            System.setProperty("intrachat.authHost","127.0.0.1");System.setProperty("intrachat.authPort",String.valueOf(server.port()));
            edt(()->{AuthenticationWindow.open();return true;});
            Window login=waitFor(()->window("Đăng nhập"));
            SwingUtilities.invokeLater(()->named(login,JButton.class,"auth-register").doClick());
            Window register=waitFor(()->window("Đăng ký tài khoản"));
            edt(()->{
                var fields=all(register,JTextField.class);assertEquals(4,fields.size());
                fields.get(0).setText("guitest");fields.get(1).setText("GUI Test");fields.get(2).setText("password123");fields.get(3).setText("password123");
                all(register,JOptionPane.class).getFirst().setValue(JOptionPane.OK_OPTION);return true;
            });
            waitFor(()->named(login,JButton.class,"auth-login").isEnabled()&&named(login,JTextField.class,"auth-username").getText().equals("guitest")?Boolean.TRUE:null);
            edt(()->{named(login,JPasswordField.class,"auth-password").setText("password123");named(login,JButton.class,"auth-login").doClick();return true;});
            JFrame chat=(JFrame)waitFor(()->window("Live LAN TCP"));
            edt(()->{chat.getJMenuBar().getMenu(0).getItem(0).doClick();return true;});
            Window directory=waitFor(()->window("Danh bạ người dùng"));
            waitFor(()->all(directory,JList.class).stream().anyMatch(list->list.getModel().getSize()==1)?Boolean.TRUE:null);
            assertTrue(edt(()->all(directory,JList.class).getFirst().getModel().getElementAt(0).toString().contains("otheruser")));
            edt(()->{directory.dispose();return true;});
            SwingUtilities.invokeLater(()->chat.getJMenuBar().getMenu(0).getItem(1).doClick());
            Window confirmation=waitFor(()->{for(Window w:Window.getWindows())if(w.isShowing()&&w instanceof JDialog&&all(w,JOptionPane.class).stream().anyMatch(p->String.valueOf(p.getMessage()).contains("Đăng xuất")))return w;return null;});
            edt(()->{all(confirmation,JOptionPane.class).getFirst().setValue(JOptionPane.YES_OPTION);return true;});
            waitFor(()->window("Đăng nhập"));
            try(AuthClient check=new AuthClient("127.0.0.1",server.port())){assertEquals("guitest",check.login("guitest","password123").username());}
        }finally{
            edt(()->{for(Window w:Window.getWindows())if(w.isDisplayable())w.dispose();return true;});
            restore("intrachat.dataDir",previousDir);restore("intrachat.authHost",previousHost);restore("intrachat.authPort",previousPort);
        }
    }
    private static void restore(String key,String value){if(value==null)System.clearProperty(key);else System.setProperty(key,value);}
}
