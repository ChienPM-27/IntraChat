package ui.dialogs;
import vn.intrachat.auth.AuthClient;
import javax.swing.*;
import javax.swing.event.*;
import java.awt.*;
import java.util.Locale;
import java.util.function.Consumer;

final class UserDirectoryDialog extends JDialog {
    private final AuthClient auth;
    private final DefaultListModel<AuthClient.User> model=new DefaultListModel<>();
    private final JList<AuthClient.User> list=new JList<>(model);
    private final JTextField search=new JTextField();
    private final JComboBox<String> filter=new JComboBox<>(new String[]{"Tất cả","Online","Offline"});
    private final Timer timer=new Timer(1000,e->refresh());
    UserDirectoryDialog(Frame owner,AuthClient auth,Consumer<AuthClient.User> connect){
        super(owner,"Danh bạ người dùng",false);this.auth=auth;
        JPanel top=new JPanel(new BorderLayout(8,0));top.add(search);top.add(filter,BorderLayout.EAST);
        search.setToolTipText("Tìm tên hoặc username");add(top,BorderLayout.NORTH);
        add(new JScrollPane(list),BorderLayout.CENTER);
        JButton button=new JButton("Kết nối / Nhắn tin");
        button.addActionListener(e->{var user=list.getSelectedValue();if(user!=null){if(!user.online()||user.port()==0){JOptionPane.showMessageDialog(this,"Người dùng chưa sẵn sàng kết nối.");return;}connect.accept(user);}});
        add(button,BorderLayout.SOUTH);setSize(480,380);setLocationRelativeTo(owner);
        search.getDocument().addDocumentListener(new DocumentListener(){public void insertUpdate(DocumentEvent e){refresh();}public void removeUpdate(DocumentEvent e){refresh();}public void changedUpdate(DocumentEvent e){refresh();}});
        filter.addActionListener(e->refresh());setDefaultCloseOperation(DISPOSE_ON_CLOSE);refresh();timer.start();
    }
    private void refresh(){
        var selected=list.getSelectedValue();String q=search.getText().strip().toLowerCase(Locale.ROOT);
        var items=auth.users().stream().filter(u->(u.displayName()+" "+u.username()).toLowerCase(Locale.ROOT).contains(q))
            .filter(u->filter.getSelectedIndex()==0||(filter.getSelectedIndex()==1)==u.online()).toList();
        if(java.util.Collections.list(model.elements()).equals(items))return;
        model.clear();items.forEach(model::addElement);
        if(selected!=null)for(int i=0;i<model.size();i++)if(model.get(i).id().equals(selected.id())){list.setSelectedIndex(i);break;}
    }
    @Override public void dispose(){timer.stop();super.dispose();}
}
