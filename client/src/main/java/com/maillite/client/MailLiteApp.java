package com.maillite.client;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.concurrent.Executors;

public class MailLiteApp extends JFrame {

    // ===== Core =====
    private MailClientAPI api;
    private IdleDetector idle;
    private WhoPoller who;
    private Thread udpThread;
    private String currentUser = "";

    // ===== Left (Folders + Users) =====
    private JRadioButton rbInbox = new JRadioButton("Inbox", true);
    private JRadioButton rbSent = new JRadioButton("Sent");
    private JRadioButton rbArchive = new JRadioButton("Archive");
    private DefaultListModel<String> usersModel = new DefaultListModel<>();
    private JList<String> usersList = new JList<>(usersModel);

    // ===== Middle: Table + Preview =====
    private JTable msgTable = new JTable();
    private InboxModel msgModel = new InboxModel();
    private JTextArea previewArea = new JTextArea();
    private JTextField searchField = new JTextField(15);

    // ===== Right: Compose =====
    private JTextField toField = new JTextField();
    private JTextField subjField = new JTextField();
    private JTextArea bodyArea = new JTextArea();
    private JButton sendBtn = new JButton("Send");

    // ===== Action buttons =====
    private JButton deleteBtn = new JButton("Archive");
    private JButton restoreBtn = new JButton("Restore");
    private JButton exportBtn = new JButton("Export");

    // ===== Status selector =====
    private JComboBox<String> statusCombo = new JComboBox<>(new String[]{"ACTIVE", "BUSY", "AWAY"});

    // ===== Status bar =====
    private JLabel statusHost = new JLabel("Disconnected");
    private JLabel statusElapsed = new JLabel("Login elapsed: 00:00");
    private JLabel statusLastLogin = new JLabel("Last login: -");
    private JLabel statusCurrent = new JLabel("Status: -");

    private javax.swing.Timer elapsedTimer;
    private long loginMillis = -1;

    // ===== Connection row =====
    private JTextField hostField = new JTextField("127.0.0.1", 10);
    private JTextField userField = new JTextField("", 8);
    private JPasswordField passField = new JPasswordField("", 8);
    private JTextField udpField = new JTextField("9000", 6);
    private JButton connectBtn = new JButton("Connect");

    // ===== Color map for senders =====
    private Map<String, Color> senderColors = new HashMap<>();
    private Color[] palette = {
            new Color(255, 230, 230), // light red
            new Color(230, 255, 230), // light green
            new Color(230, 230, 255), // light blue
            new Color(255, 255, 200), // light yellow
            new Color(255, 230, 255), // light magenta
            new Color(230, 255, 255), // light cyan
            new Color(255, 220, 180), // light orange
            new Color(220, 255, 220)  // light lime
    };
    private int colorIndex = 0;

    // ===== Client Log =====
    private JTextArea clientLogArea = new JTextArea();
    private SimpleDateFormat logDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public MailLiteApp() {
        super("MailLite Client");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());
        setSize(1300, 750);
        setLocationRelativeTo(null);

        // ===== Top (Connection controls) =====
        JPanel conn = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        conn.add(new JLabel("Host:")); conn.add(hostField);
        conn.add(new JLabel("User:")); conn.add(userField);
        conn.add(new JLabel("Pass:")); conn.add(passField);
        conn.add(new JLabel("UDP:"));  conn.add(udpField);
        conn.add(connectBtn);
        conn.add(Box.createHorizontalStrut(20));
        conn.add(new JLabel("Status:"));
        conn.add(statusCombo);
        add(conn, BorderLayout.NORTH);

        // ===== Left pane =====
        JPanel left = new JPanel(new BorderLayout(8, 8));
        left.setBorder(new EmptyBorder(8, 8, 8, 8));
        left.setPreferredSize(new Dimension(200, 0));

        // Folders
        JPanel folders = new JPanel(new GridLayout(0,1,4,4));
        folders.setBorder(BorderFactory.createTitledBorder("Folders"));
        ButtonGroup grp = new ButtonGroup();
        grp.add(rbInbox); grp.add(rbSent); grp.add(rbArchive);
        folders.add(rbInbox); folders.add(rbSent); folders.add(rbArchive);
        left.add(folders, BorderLayout.NORTH);

        // Online users
        JPanel online = new JPanel(new BorderLayout());
        online.setBorder(BorderFactory.createTitledBorder("Online Users"));
        usersList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        online.add(new JScrollPane(usersList), BorderLayout.CENTER);
        left.add(online, BorderLayout.CENTER);

        // ===== Middle =====
        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.setBorder(new EmptyBorder(8, 0, 8, 0));

        // ==== Message header with buttons ====
        JPanel msgHeader = new JPanel(new BorderLayout());
        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        searchPanel.add(new JLabel("Search:"));
        searchPanel.add(searchField);
        msgHeader.add(searchPanel, BorderLayout.WEST);

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        btnPanel.add(deleteBtn);
        btnPanel.add(restoreBtn);
        btnPanel.add(exportBtn);
        msgHeader.add(btnPanel, BorderLayout.EAST);

        JPanel msgListPanel = new JPanel(new BorderLayout());
        msgListPanel.setBorder(BorderFactory.createTitledBorder("Messages"));
        msgListPanel.add(msgHeader, BorderLayout.NORTH);

        msgTable.setModel(msgModel);
        msgTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        msgTable.setDefaultRenderer(Object.class, new SenderColorRenderer());
        msgListPanel.add(new JScrollPane(msgTable), BorderLayout.CENTER);

        // Preview
        JPanel previewPanel = new JPanel(new BorderLayout());
        previewPanel.setBorder(BorderFactory.createTitledBorder("Preview"));
        previewArea.setEditable(false);
        previewArea.setLineWrap(true);
        previewArea.setWrapStyleWord(true);
        previewPanel.add(new JScrollPane(previewArea), BorderLayout.CENTER);

        JSplitPane midSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, msgListPanel, previewPanel);
        midSplit.setResizeWeight(0.5);
        center.add(midSplit, BorderLayout.CENTER);

        // ===== Right (Compose) =====
        JPanel right = new JPanel(new BorderLayout(8, 8));
        right.setBorder(new EmptyBorder(8, 8, 8, 8));
        right.setPreferredSize(new Dimension(280, 0));

        JPanel composeTop = new JPanel(new GridBagLayout());
        composeTop.setBorder(BorderFactory.createTitledBorder("Compose"));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4,4,4,4); gc.fill = GridBagConstraints.HORIZONTAL;

        gc.gridx=0; gc.gridy=0; composeTop.add(new JLabel("To:"), gc);
        gc.gridx=1; gc.gridy=0; gc.weightx=1; composeTop.add(toField, gc);
        gc.gridx=0; gc.gridy=1; gc.weightx=0; composeTop.add(new JLabel("Subject:"), gc);
        gc.gridx=1; gc.gridy=1; gc.weightx=1; composeTop.add(subjField, gc);

        right.add(composeTop, BorderLayout.NORTH);

        bodyArea.setLineWrap(true);
        bodyArea.setWrapStyleWord(true);
        right.add(new JScrollPane(bodyArea), BorderLayout.CENTER);

        JPanel composeBottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        composeBottom.add(sendBtn);
        right.add(composeBottom, BorderLayout.SOUTH);

        // Final layout: left | center | right
        JPanel mainPanel = new JPanel(new BorderLayout());
        mainPanel.add(left, BorderLayout.WEST);
        mainPanel.add(center, BorderLayout.CENTER);
        mainPanel.add(right, BorderLayout.EAST);

        // ===== Log Panel at bottom =====
        JPanel logPanel = new JPanel(new BorderLayout());
        logPanel.setBorder(BorderFactory.createTitledBorder("Client Log"));
        clientLogArea.setEditable(false);
        clientLogArea.setRows(4);
        clientLogArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        logPanel.add(new JScrollPane(clientLogArea), BorderLayout.CENTER);
        logPanel.setPreferredSize(new Dimension(0, 100));

        JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, mainPanel, logPanel);
        mainSplit.setResizeWeight(0.85);
        add(mainSplit, BorderLayout.CENTER);

        // ===== Status bar =====
        JPanel status = new JPanel(new GridLayout(1,4));
        status.setBorder(new EmptyBorder(4,8,6,8));
        status.add(statusHost);
        status.add(statusElapsed);
        status.add(statusLastLogin);
        status.add(statusCurrent);
        add(status, BorderLayout.SOUTH);

        // =====================================================
        // ================== EVENT LISTENERS ==================
        // =====================================================

        // CONNECT BUTTON
        connectBtn.addActionListener(e -> {
            connectBtn.setEnabled(false);

            new Thread(() -> {
                try {
                    String host = hostField.getText().trim();
                    String user = userField.getText().trim();
                    String pass = new String(passField.getPassword());
                    int udp = Integer.parseInt(udpField.getText().trim());

                    currentUser = user;
                    api = new MailClientAPI(host, 2525);
                    api.helo(user, udp);

                    boolean ok = api.auth(user, pass);
                    if (!ok) throw new RuntimeException("Bad credentials");

                    log("AUTH", "Login successful for user: " + user);

                    idle = new IdleDetector(api, 30000); // 30 seconds
                    idle.start();

                    who = new WhoPoller(api, () -> SwingUtilities.invokeLater(this::refreshUsers));
                    who.start();

                    UdpListener listener = new UdpListener(
                            udp,
                            msg -> {
                                log("UDP", "Received: " + msg);
                                if (msg.startsWith("NOTIFY NEWMAIL") && rbInbox.isSelected())
                                    safeRefreshInbox(false);
                            }
                    );

                    udpThread = new Thread(listener, "UdpListener");
                    udpThread.setDaemon(true);
                    udpThread.start();

                    // load inbox
                    List<String> lines = api.list(false);

                    SwingUtilities.invokeLater(() -> {
                        msgModel.setLines(lines);
                        setConnectedUI(true, host, 2525);
                        connectBtn.setEnabled(true);
                    });

                } catch (Throwable ex) {
                    log("ERROR", "Connect failed: " + ex.getMessage());
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(this, "Connect failed: " + ex.getMessage());
                        setConnectedUI(false, "", -1);
                        connectBtn.setEnabled(true);
                    });
                }

            }, "ConnectWorker").start();
        });

        // Status combo
        statusCombo.addActionListener(e -> {
            if (api == null) return;
            String newStatus = (String) statusCombo.getSelectedItem();
            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    api.setStatus(newStatus);
                    log("STATUS", "Changed to: " + newStatus);
                    SwingUtilities.invokeLater(() -> statusCurrent.setText("Status: " + newStatus));
                } catch (Exception ex) {
                    log("ERROR", "Status change failed: " + ex.getMessage());
                }
            });
        });

        // Folders
        rbInbox.addActionListener(e -> safeRefreshInbox(false));
        rbSent.addActionListener(e -> safeRefreshSent());
        rbArchive.addActionListener(e -> safeRefreshArchive());

        // Search
        searchField.addActionListener(e -> applySearch());
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { applySearch(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { applySearch(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { applySearch(); }
        });

        // Table double-click → open message
        msgTable.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) openSelectedMessage();
            }
        });

        // Users click → fill "To"
        usersList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                String sel = usersList.getSelectedValue();
                if (sel != null) toField.setText(sel.split("\\s+")[0]);
            }
        });

        // SEND
        sendBtn.addActionListener(e -> Executors.newSingleThreadExecutor().execute(() -> {
            try {
                String to = toField.getText().trim();
                if (to.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Recipient required!");
                    return;
                }

                long id = api.send(currentUser, List.of(to.split(",")), subjField.getText(), bodyArea.getText());
                log("SEND", "Message sent to " + to + ", ID=" + id);

                SwingUtilities.invokeLater(() -> {
                    JOptionPane.showMessageDialog(this, "Message sent. ID=" + id);
                    subjField.setText("");
                    bodyArea.setText("");
                });

                if (rbSent.isSelected()) safeRefreshSent();
                else safeRefreshInbox(false);

            } catch (Exception ex) {
                log("ERROR", "Send failed: " + ex.getMessage());
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, "Send failed: " + ex.getMessage()));
            }
        }));

        // DELETE (Archive) button
        deleteBtn.addActionListener(e -> {
            int row = msgTable.getSelectedRow();
            if (row < 0) {
                JOptionPane.showMessageDialog(this, "No message selected.");
                return;
            }

            long id = msgModel.idAt(row);

            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    boolean ok = api.dele(id);
                    log("ARCHIVE", "Message ID=" + id + " archived: " + ok);
                    SwingUtilities.invokeLater(() -> {
                        if (ok) {
                            JOptionPane.showMessageDialog(this, "Archived.");
                            refreshCurrentFolder();
                        } else {
                            JOptionPane.showMessageDialog(this, "Archive failed!");
                        }
                    });
                } catch (Exception ex1) {
                    log("ERROR", "Archive error: " + ex1.getMessage());
                    SwingUtilities.invokeLater(() ->
                            JOptionPane.showMessageDialog(this, "Archive error: " + ex1.getMessage()));
                }
            });
        });

        // RESTORE button
        restoreBtn.addActionListener(e -> {
            int row = msgTable.getSelectedRow();
            if (row < 0) {
                JOptionPane.showMessageDialog(this, "No message selected.");
                return;
            }

            long id = msgModel.idAt(row);

            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    boolean ok = api.restore(id);
                    log("RESTORE", "Message ID=" + id + " restored: " + ok);
                    SwingUtilities.invokeLater(() -> {
                        if (ok) {
                            JOptionPane.showMessageDialog(this, "Restored to Inbox.");
                            safeRefreshArchive();
                        } else {
                            JOptionPane.showMessageDialog(this, "Restore failed!");
                        }
                    });
                } catch (Exception ex1) {
                    log("ERROR", "Restore error: " + ex1.getMessage());
                    SwingUtilities.invokeLater(() ->
                            JOptionPane.showMessageDialog(this, "Restore error: " + ex1.getMessage()));
                }
            });
        });

        // EXPORT button
        // EXPORT button
        // EXPORT button
        exportBtn.addActionListener(e -> {
            String sel = usersList.getSelectedValue();
            if (sel == null) {
                JOptionPane.showMessageDialog(this,
                        "Select a user from Online Users to export conversation.");
                return;
            }
            String peer = sel.split("\\s+")[0]; // الشخص الذي نريد المحادثة معه

            JFileChooser fc = new JFileChooser();
            fc.setSelectedFile(new File("export-" + currentUser + "-" + peer + ".txt"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

            Executors.newSingleThreadExecutor().execute(() -> {
                try {

                    // كائن داخلي يحمل الرسالة + التايم ستامب
                    class MsgWithTS {
                        MailClientAPI.Retrieved r;
                        long ts;
                        MsgWithTS(MailClientAPI.Retrieved r, long ts){
                            this.r = r;
                            this.ts = ts;
                        }
                    }

                    List<MsgWithTS> msgs = new ArrayList<>();

                    // ================================
                    // 1) Inbox
                    // ================================
                    for (String line : api.list(false)) {
                        String[] t = line.split(" ");
                        long id = Long.parseLong(t[0]);
                        long ts = Long.parseLong(t[3]);
                        var r = api.retr(id);

                        if (r != null) {
                            String from = extractHeader(r.headers, "FROM:");
                            String to   = extractHeader(r.headers, "TO:");

                            boolean match = false;

                            // إذا هو المرسل
                            if (from.equals(peer))
                                match = true;

                            // إذا الشخص موجود ضمن قائمة المستلمين
                            for (String x : to.split(",")) {
                                if (x.trim().equals(peer)) {
                                    match = true;
                                }
                            }

                            if (match) msgs.add(new MsgWithTS(r, ts));
                        }
                    }

                    // ================================
                    // 2) Sent
                    // ================================
                    for (String line : api.listSent()) {
                        String[] t = line.split(" ");
                        long id = Long.parseLong(t[0]);
                        long ts = Long.parseLong(t[3]);
                        var r = api.retr(id);

                        if (r != null) {
                            String from = extractHeader(r.headers, "FROM:");
                            String to   = extractHeader(r.headers, "TO:");

                            boolean match = false;

                            // إذا هو المرسل
                            if (from.equals(peer))
                                match = true;

                            // إذا الشخص موجود ضمن قائمة المستلمين
                            for (String x : to.split(",")) {
                                if (x.trim().equals(peer)) {
                                    match = true;
                                }
                            }

                            if (match) msgs.add(new MsgWithTS(r, ts));
                        }
                    }

                    // ترتيب حسب الوقت
                    msgs.sort(Comparator.comparingLong(m -> m.ts));

                    // تحويل لقائمة بسيطة
                    List<MailClientAPI.Retrieved> finalList = new ArrayList<>();
                    for (var m : msgs) finalList.add(m.r);

                    // التصدير
                    ExportUtil.exportConversation(currentUser, peer, finalList, fc.getSelectedFile());

                    log("EXPORT", "Exported conversation with " + peer);
                    SwingUtilities.invokeLater(() ->
                            JOptionPane.showMessageDialog(this,
                                    "Exported to " + fc.getSelectedFile().getName()));

                } catch (Exception ex) {
                    log("ERROR", "Export failed: " + ex.getMessage());
                    SwingUtilities.invokeLater(() ->
                            JOptionPane.showMessageDialog(this,
                                    "Export failed: " + ex.getMessage()));
                }
            });
        });



        // Table selection → Preview
        msgTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting())
                Executors.newSingleThreadExecutor().execute(this::openSelectedMessage);
        });
    }

    // ====================== Helpers ==========================

    private void log(String type, String msg) {
        String timestamp = logDateFormat.format(new Date());
        String line = "[" + timestamp + "] [" + type + "] " + msg + "\n";
        SwingUtilities.invokeLater(() -> {
            clientLogArea.append(line);
            clientLogArea.setCaretPosition(clientLogArea.getDocument().getLength());
        });
    }

    private void openSelectedMessage() {
        try {
            int row = msgTable.getSelectedRow();
            if (row < 0 || api == null) return;

            long id = msgModel.idAt(row);
            var r = api.retr(id);

            if (r != null) {
                log("RETR", "Retrieved message ID=" + id);
                SwingUtilities.invokeLater(() -> {
                    String preview = "From: " + extractHeader(r.headers, "FROM:") + "\n";
                    preview += "To: " + extractHeader(r.headers, "TO:") + "\n";
                    preview += "Subject: " + extractHeader(r.headers, "SUBJ:") + "\n\n";
                    preview += r.body;
                    previewArea.setText(preview);
                });
            }

        } catch (Exception ex) {
            log("ERROR", "Preview failed: " + ex.getMessage());
        }
    }

    private String extractHeader(String headers, String key) {
        if (headers == null) return "";
        String[] parts = headers.split("\\s+");
        for (String p : parts) {
            if (p.startsWith(key)) return p.substring(key.length());
        }
        return "";
    }

    private void refreshUsers() {
        List<WhoPoller.UserRow> rows = who.getSnapshot();
        usersModel.clear();
        for (var r : rows) usersModel.addElement(r.user + " (" + r.status + ")");
    }

    private void refreshCurrentFolder() {
        if (rbInbox.isSelected()) safeRefreshInbox(false);
        else if (rbSent.isSelected()) safeRefreshSent();
        else if (rbArchive.isSelected()) safeRefreshArchive();
    }

    private void safeRefreshInbox(boolean unreadOnly) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<String> lines = api.list(unreadOnly);
                SwingUtilities.invokeLater(() -> {
                    msgModel.setLines(lines);
                    applySearch();
                });
            } catch (Exception ex) {
                log("ERROR", "Refresh inbox failed: " + ex.getMessage());
            }
        });
    }

    private void safeRefreshSent() {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<String> lines = api.listSent();
                SwingUtilities.invokeLater(() -> {
                    msgModel.setLines(lines);
                    applySearch();
                });
            } catch (Exception ex) {
                log("ERROR", "Refresh sent failed: " + ex.getMessage());
            }
        });
    }

    private void safeRefreshArchive() {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<String> lines = api.listArchive();
                SwingUtilities.invokeLater(() -> {
                    msgModel.setLines(lines);
                    applySearch();
                });
            } catch (Exception ex) {
                log("ERROR", "Refresh archive failed: " + ex.getMessage());
            }
        });
    }

    private void applySearch() {
        String q = searchField.getText().trim().toLowerCase();
        msgModel.filter(q);
    }

    private Color getColorForSender(String sender) {
        if (sender == null) sender = "";
        if (!senderColors.containsKey(sender)) {
            senderColors.put(sender, palette[colorIndex % palette.length]);
            colorIndex++;
        }
        return senderColors.get(sender);
    }

    private void setConnectedUI(boolean ok, String host, int port) {
        if (ok) {
            statusHost.setText("Connected to " + host + ":" + port);
            statusCurrent.setText("Status: ACTIVE");

            loginMillis = System.currentTimeMillis();
            startElapsedTimer();

            // Show last login (for demo, we just show current time)
            SimpleDateFormat sdf = new SimpleDateFormat("MM/dd/yyyy HH:mm");
            statusLastLogin.setText("Last login: " + sdf.format(new Date()));
        } else {
            statusHost.setText("Disconnected");
            statusElapsed.setText("Login elapsed: 00:00");
            statusCurrent.setText("Status: -");
            if (elapsedTimer != null) elapsedTimer.stop();
        }
    }

    private void startElapsedTimer() {
        if (elapsedTimer != null) elapsedTimer.stop();
        elapsedTimer = new javax.swing.Timer(1000, e -> {
            if (loginMillis < 0) return;
            long sec = (System.currentTimeMillis() - loginMillis) / 1000;
            long m = sec / 60, s = sec % 60;
            statusElapsed.setText(String.format("Login elapsed: %02d:%02d", m, s));
        });
        elapsedTimer.start();
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new MailLiteApp().setVisible(true));
    }

    // ================= Table Model =================

    class InboxModel extends AbstractTableModel {
        List<Object[]> allData = new ArrayList<>();
        List<Object[]> filteredData = new ArrayList<>();

        public void setLines(List<String> list) {
            allData.clear();
            for (String s : list) {
                String[] t = s.split(" ");
                if (t.length >= 4) {
                    allData.add(new Object[]{
                            Long.parseLong(t[0]),
                            t[1],
                            Integer.parseInt(t[2]),
                            Long.parseLong(t[3])
                    });
                }
            }
            filteredData = new ArrayList<>(allData);
            fireTableDataChanged();
        }

        public void filter(String query) {
            if (query == null || query.isEmpty()) {
                filteredData = new ArrayList<>(allData);
            } else {
                filteredData = new ArrayList<>();
                for (Object[] row : allData) {
                    String from = (String) row[1];
                    if (from.toLowerCase().contains(query)) {
                        filteredData.add(row);
                    }
                }
            }
            fireTableDataChanged();
        }

        public long idAt(int row) {
            if (row < 0 || row >= filteredData.size()) return -1;
            return (long) filteredData.get(row)[0];
        }

        public String fromAt(int row) {
            if (row < 0 || row >= filteredData.size()) return "";
            return (String) filteredData.get(row)[1];
        }

        @Override public int getRowCount() { return filteredData.size(); }
        @Override public int getColumnCount() { return 4; }

        @Override
        public Object getValueAt(int r, int c) {
            if (r < 0 || r >= filteredData.size()) return "";
            Object val = filteredData.get(r)[c];
            if (c == 3) {
                // Format timestamp
                long ts = (long) val;
                return new SimpleDateFormat("MM/dd HH:mm").format(new Date(ts));
            }
            return val;
        }

        @Override
        public String getColumnName(int c) {
            return switch (c) {
                case 0 -> "ID";
                case 1 -> "FROM";
                case 2 -> "SIZE";
                default -> "TIME";
            };
        }
    }

    // ================= Color Renderer =================

    class SenderColorRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                                                       boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (!isSelected) {
                String sender = msgModel.fromAt(row);
                c.setBackground(getColorForSender(sender));
            }
            return c;
        }
    }
}