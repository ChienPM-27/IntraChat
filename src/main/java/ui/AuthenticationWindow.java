package ui;
import vn.intrachat.auth.AuthClient;
import vn.intrachat.application.*;
import vn.intrachat.transport.LocalIpv4;
import ui.dialogs.LanConnectionDialog;
import javax.swing.*;
import java.awt.*;
import java.net.*;
import java.nio.file.*;

final class AuthenticationWindow extends JFrame {
    private final JTextField server=new JTextField(System.getProperty("intrachat.authHost","127.0.0.1"),18);
    private final JTextField port=new JTextField(System.getProperty("intrachat.authPort","9090"),6);
    private final JTextField username=new JTextField(System.getProperty("intrachat.user",""),18);
    private final JPasswordField password=new JPasswordField(18);
    private final JButton login=new JButton("Đăng nhập"), register=new JButton("Đăng ký");
    private final JLabel status=new JLabel("Kết nối máy chủ trong LAN tin cậy (không mã hóa).");
    static void open(){new AuthenticationWindow().setVisible(true);}
    private AuthenticationWindow(){
        super("IntraChat — Đăng nhập");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel p=new JPanel(new GridLayout(0,2,8,8));p.setBorder(BorderFactory.createEmptyBorder(20,20,20,20));
        p.add(new JLabel("Máy chủ"));p.add(server);p.add(new JLabel("Cổng"));p.add(port);
        p.add(new JLabel("Tên đăng nhập"));p.add(username);p.add(new JLabel("Mật khẩu"));p.add(password);
        p.add(login);p.add(register);add(p,BorderLayout.CENTER);add(status,BorderLayout.SOUTH);
        login.setName("auth-login");register.setName("auth-register");username.setName("auth-username");password.setName("auth-password");
        login.addActionListener(e->login());register.addActionListener(e->register());getRootPane().setDefaultButton(login);
        pack();setLocationRelativeTo(null);
    }
    private AuthClient client(){return new AuthClient(server.getText().strip(),Integer.parseInt(port.getText().strip()));}
    private void busy(boolean value){login.setEnabled(!value);register.setEnabled(!value);}
    private void error(Exception e){busy(false);status.setText("Lỗi: "+e.getMessage());pack();}
    private void register(){
        JTextField user=new JTextField(username.getText()),name=new JTextField();
        JPasswordField pw=new JPasswordField(),confirm=new JPasswordField();
        JPanel p=new JPanel(new GridLayout(0,2,8,8));
        p.add(new JLabel("Tên đăng nhập"));p.add(user);p.add(new JLabel("Tên hiển thị"));p.add(name);
        p.add(new JLabel("Mật khẩu (8+ ký tự)"));p.add(pw);p.add(new JLabel("Xác nhận"));p.add(confirm);
        if(JOptionPane.showConfirmDialog(this,p,"Đăng ký tài khoản",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        String u=user.getText(),n=name.getText(),secret=new String(pw.getPassword());
        if(!secret.equals(new String(confirm.getPassword()))){status.setText("Mật khẩu xác nhận không khớp.");return;}
        final AuthClient c;try{c=client();}catch(Exception ex){error(ex);return;}busy(true);
        Thread.ofVirtual().start(()->{try(c){c.register(u,n,secret);SwingUtilities.invokeLater(()->{username.setText(u);password.setText("");status.setText("Đăng ký thành công. Hãy đăng nhập.");busy(false);});}
            catch(Exception ex){SwingUtilities.invokeLater(()->error(ex));}});
    }
    private void login(){
        final AuthClient c;try{c=client();}catch(Exception ex){error(ex);return;}
        String u=username.getText(),secret=new String(password.getPassword());
        String selectedHost=server.getText().strip(),selectedPort=port.getText().strip();busy(true);
        Thread.ofVirtual().start(()->{
            LiveChatService live=null;
            try{
                var account=c.login(u,secret);
                Path dir=LocalProfile.defaultDataRoot().resolve("accounts").resolve(account.id().toString());
                Files.createDirectories(dir);
                LocalProfile profile=new LocalProfile(account.id(),account.displayName(),dir);
                live=new LiveChatService(profile);
                LiveChatService initialized=live;
                SwingUtilities.invokeLater(()->{
                    if(!isDisplayable()){initialized.close();Thread.ofVirtual().start(c::close);return;}
                    try{
                        var dialog=new LanConnectionDialog(profile,initialized,LocalIpv4.detect(),c,AuthenticationWindow::open);
                        dialog.start(true);System.setProperty("intrachat.authHost",selectedHost);System.setProperty("intrachat.authPort",selectedPort);dispose();
                    }catch(Exception e){initialized.close();Thread.ofVirtual().start(c::close);error(e);}
                });
            }catch(Exception ex){if(live!=null)live.close();c.close();SwingUtilities.invokeLater(()->error(ex));}
        });
    }
}
