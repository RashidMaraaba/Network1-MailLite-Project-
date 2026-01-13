package com.maillite.server;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Timer;
import java.util.TimerTask;

public class AdminConsoleGUI extends JFrame {

    private JTable usersTable;
    private JTextArea logsArea;
    private JTextField usernameField, passwordField, cleanupField, udpField;

    private static final Path LOG_FILE = Path.of("logs/server.log");

    public AdminConsoleGUI() {
        setTitle("MailLite Server Console");
        setSize(900, 600);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        // ================ LEFT SIDE: Online users ===========================
        JPanel left = new JPanel(new BorderLayout());
        left.setBorder(BorderFactory.createTitledBorder("Online Users"));

        String[] cols = {"Username", "Status", "IP", "Last Seen", "UDP Port"};
        usersTable = new JTable(new DefaultTableModel(cols, 0));
        left.add(new JScrollPane(usersTable), BorderLayout.CENTER);

        // Add/remove user panel
        JPanel addPanel = new JPanel(new GridLayout(3, 2));
        addPanel.setBorder(BorderFactory.createTitledBorder("Add / Remove User"));

        addPanel.add(new JLabel("Username:"));
        usernameField = new JTextField();
        addPanel.add(usernameField);

        addPanel.add(new JLabel("Password:"));
        passwordField = new JTextField();
        addPanel.add(passwordField);

        JButton addBtn = new JButton("Add User");
        JButton delBtn = new JButton("Remove User");

        addPanel.add(addBtn);
        addPanel.add(delBtn);

        left.add(addPanel, BorderLayout.SOUTH);
        add(left, BorderLayout.WEST);

        // ================== CENTER: Logs ================================
        logsArea = new JTextArea();
        logsArea.setEditable(false);

        JPanel logsPanel = new JPanel(new BorderLayout());
        logsPanel.setBorder(BorderFactory.createTitledBorder("Server Logs"));
        logsPanel.add(new JScrollPane(logsArea), BorderLayout.CENTER);

        add(logsPanel, BorderLayout.CENTER);

        // ================== RIGHT PANEL: Settings ============================
        JPanel right = new JPanel(new GridLayout(7, 1));
        right.setBorder(BorderFactory.createTitledBorder("Settings"));

        right.add(new JLabel("Cleanup Days:"));
        cleanupField = new JTextField("30");
        right.add(cleanupField);

        right.add(new JLabel("UDP Port:"));
        udpField = new JTextField("10000");
        right.add(udpField);

        JButton saveBtn = new JButton("Save Settings");
        right.add(saveBtn);

        // ---------------- ADD CLEAR LOGS BUTTON ----------------
        JButton clearLogsBtn = new JButton("Clear Logs");
        right.add(clearLogsBtn);

        add(right, BorderLayout.EAST);

        // ================= EVENT HANDLERS =======================
        addBtn.addActionListener(e -> {
            String u = usernameField.getText().trim();
            String p = passwordField.getText().trim();
            if (u.isEmpty() || p.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Fill username and password.");
                return;
            }
            boolean ok = UserStore.addUser(u, p);
            JOptionPane.showMessageDialog(this, ok ? "User added." : "Duplicate username!");
        });

        delBtn.addActionListener(e -> {
            String u = usernameField.getText().trim();
            if (u.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Enter username.");
                return;
            }
            boolean ok = UserStore.removeUser(u);
            JOptionPane.showMessageDialog(this, ok ? "User removed." : "User not found!");
        });

        saveBtn.addActionListener(e -> {
            JOptionPane.showMessageDialog(this, "Settings saved (not implemented).");
        });

        // ------------ CLEAR LOGS ACTION ---------------
        clearLogsBtn.addActionListener(e -> {
            try {
                if (Files.exists(LOG_FILE)) {
                    Files.delete(LOG_FILE);   // مسح ملف اللوق نهائيًا
                }
                logsArea.setText(""); // يمسح الشاشة مباشرة
                JOptionPane.showMessageDialog(this, "Logs cleared!");
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Error clearing logs!");
                ex.printStackTrace();
            }
        });

        // Auto-refresh UI
        autoRefresh();
    }

    // ================= REFRESHERS =============================

    private void autoRefresh() {
        Timer t = new Timer(true);
        t.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                refreshUsers();
                refreshLogs();
            }
        }, 0, 2000);
    }

    private void refreshUsers() {
        SwingUtilities.invokeLater(() -> {
            DefaultTableModel model = (DefaultTableModel) usersTable.getModel();
            model.setRowCount(0);

            for (RosterService.Entry e : RosterService.snapshot()) {
                model.addRow(new Object[]{
                        e.username,
                        e.status,
                        e.ip,
                        e.lastSeen,
                        e.udpPort
                });
            }
        });
    }

    private void refreshLogs() {
        SwingUtilities.invokeLater(() -> {
            try {
                if (Files.exists(LOG_FILE)) {
                    logsArea.setText(Files.readString(LOG_FILE));
                } else {
                    logsArea.setText("(No logs yet)");
                }
            } catch (Exception ignored) {}
        });
    }
}
