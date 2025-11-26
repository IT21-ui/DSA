
import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.util.LinkedList;
import java.util.Queue;
import java.util.Stack;
import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

public class TowerOfHanoiGame {

    public static void main(String[] args) {
        // Launch GUI in Event Dispatch Thread
        SwingUtilities.invokeLater(() -> {
            HanoiFrame frame = new HanoiFrame();
            frame.setVisible(true);
        });
    }
}

// Main application window
class HanoiFrame extends JFrame {

    public HanoiFrame() {
        setTitle("Tower of Hanoi");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1200, 600);
        setLocationRelativeTo(null); // center window
        setResizable(false);

        GamePanel panel = new GamePanel();
        add(panel); // main game panel
    }
}

// Main game panel
class GamePanel extends JPanel {

    // --- Game state ---
    private final Stack<Integer>[] towers; // 3 towers as stacks
    private int numDisks = 5; // default number of disks
    private int movesMade = 0; // track moves
    private final Queue<String> solverSteps = new LinkedList<>(); // auto-solver steps
    private final Stack<Move> history = new Stack<>(); // for undo
    private final Queue<String> moveLog = new LinkedList<>(); // player move log

    // --- UI controls ---
    private JTextPane moveLogArea;
    private JLabel statusLabel;
    private JLabel timerLabel;
    private JComboBox<String> levelCombo;
    private JButton autoSolveButton, restartButton, undoButton;

    // --- Interaction state ---
    private int selectedTower = -1; // currently picked tower (-1 = none)

    // --- Timer ---
    private Timer gameTimer;
    private long startTime = 0L; // to track elapsed time

    // --- Audio ---
    private Clip currentClip = null;

    // --- Layout constants ---
    private static final int MOVE_LOG_WIDTH = 200;
    private static final int MOVE_LOG_HEIGHT = 400;
    private static final int BASE_MARGIN = 50;
    private static final int TOWER_POLE_HEIGHT = 200;
    private static final int DISK_HEIGHT = 20;
    private static final int MAX_DISKS = 20;

    @SuppressWarnings("unchecked")
    public GamePanel() {
        // initialize towers
        towers = new Stack[3];
        for (int i = 0; i < 3; i++) {
            towers[i] = new Stack<>();
        }

        // Place disks on first tower (largest at bottom)
        for (int size = numDisks; size >= 1; size--) {
            towers[0].push(size);
        }

        setLayout(null);
        setBackground(Color.WHITE);

        setupControls(); // buttons, labels, combo box
        setupMoveLog(); // move log panel
        setupMouseHandling(); // click handling

        initTowers(numDisks); // initialize game state
    }

    // -------- UI setup --------
    private void setupControls() {
        statusLabel = new JLabel("Moves: 0");
        statusLabel.setBounds(10, 10, 120, 25);
        add(statusLabel);

        timerLabel = new JLabel("Time: 0s", SwingConstants.CENTER);
        timerLabel.setBounds(340, 40, 120, 25);
        add(timerLabel);

        levelCombo = new JComboBox<>(new String[]{
            "Easy (3 disks)", "Medium (5 disks)", "Hard (7 disks)"
        });
        levelCombo.setBounds(170, 10, 150, 25);
        levelCombo.setSelectedIndex(1); // default 5 disks
        levelCombo.addActionListener(e -> changeLevel());
        add(levelCombo);

        autoSolveButton = new JButton("Auto Solve");
        autoSolveButton.setBounds(330, 10, 120, 25);
        autoSolveButton.addActionListener(e -> runAutoSolver());
        add(autoSolveButton);

        restartButton = new JButton("Restart");
        restartButton.setBounds(460, 10, 120, 25);
        restartButton.addActionListener(e -> restartDialog());
        add(restartButton);

        undoButton = new JButton("Undo");
        undoButton.setBounds(590, 10, 80, 25);
        undoButton.addActionListener(e -> undoMove());
        add(undoButton);
    }

    private void setupMoveLog() {
        JTextPane logPane = new JTextPane();
        logPane.setEditable(false);
        logPane.setFont(new Font("Monospaced", Font.PLAIN, 12));

        // center and bold the title
        StyledDocument doc = logPane.getStyledDocument();
        SimpleAttributeSet titleStyle = new SimpleAttributeSet();
        StyleConstants.setAlignment(titleStyle, StyleConstants.ALIGN_CENTER);
        StyleConstants.setBold(titleStyle, true);
        try {
            doc.insertString(doc.getLength(), "MOVE LOG\n", titleStyle);
            doc.setParagraphAttributes(0, doc.getLength(), titleStyle, false);
        } catch (BadLocationException ignored) {
        }

        JScrollPane scroll = new JScrollPane(logPane);
        int panelWidth = 1150;
        scroll.setBounds(panelWidth - MOVE_LOG_WIDTH - 10, 50, MOVE_LOG_WIDTH, MOVE_LOG_HEIGHT);
        add(scroll);

        moveLogArea = logPane;
    }

    private void setupMouseHandling() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int clickedTower = getTowerClicked(e.getX());
                if (clickedTower == -1) {
                    return;
                }

                if (selectedTower == -1) {
                    // Pick up top disk from this tower
                    if (!towers[clickedTower].isEmpty()) {
                        selectedTower = clickedTower;
                        playSound("Pick.wav");
                        repaint();
                    }
                } else {
                    // Move disk from selectedTower -> clickedTower
                    if (startTime == 0) {
                        startTimer(); // start timer on first move

                    }
                    makeMove(selectedTower, clickedTower);
                    selectedTower = -1;
                    repaint();

                    // Check if solved
                    if (isSolved()) {
                        stopTimer();
                        playSound("Success.wav");
                        long elapsed = (System.currentTimeMillis() - startTime) / 1000;
                        JOptionPane.showMessageDialog(GamePanel.this,
                                "Nice! You solved it in " + movesMade + " moves.\n"
                                + "Minimum moves: " + minimalMoves(numDisks) + "\n"
                                + "Time: " + elapsed + "s");
                    }
                }
            }
        });
    }

    // -------- Game logic --------
    private void changeLevel() {
        int idx = levelCombo.getSelectedIndex();
        numDisks = switch (idx) {
            case 0 ->
                3;
            case 1 ->
                5;
            case 2 ->
                7;
            default ->
                5;
        };
        initTowers(numDisks);
        repaint();
    }

    private void initTowers(int n) {
        // clear all towers
        for (Stack<Integer> tower : towers) {
            tower.clear();
        }

        // load disks biggest → smallest
        for (int d = n; d >= 1; d--) {
            towers[0].push(d);
        }

        movesMade = 0;
        solverSteps.clear();
        history.clear();
        moveLog.clear();
        updateMoveLog();
        selectedTower = -1;

        statusLabel.setText("Moves: 0");

        // reset timer
        startTime = 0;
        if (gameTimer != null) {
            gameTimer.stop();
        }
        timerLabel.setText("Time: 0s");
    }

    private void makeMove(int from, int to) {
        if (from == to || towers[from].isEmpty()) {
            return;
        }

        int disk = towers[from].peek();
        if (!towers[to].isEmpty() && towers[to].peek() < disk) {
            return; // illegal move
        }
        towers[from].pop();
        towers[to].push(disk);
        movesMade++;
        statusLabel.setText("Moves: " + movesMade);
        history.push(new Move(from, to, disk));

        moveLog.add("Moved disk " + disk + " from " + pegName(from) + " to " + pegName(to));
        updateMoveLog();

        playSound("drop.wav");
    }

    private void undoMove() {
        if (history.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Nothing to undo.");
            return;
        }

        Move last = history.pop();
        if (!towers[last.to].isEmpty() && towers[last.to].peek() == last.disk) {
            // reverse move
            towers[last.to].pop();
            towers[last.from].push(last.disk);
            movesMade--;
            statusLabel.setText("Moves: " + movesMade);

            moveLog.add("Undo: moved disk " + last.disk + " back to " + pegName(last.from));
            updateMoveLog();

            repaint();
            playSound("undo.wav");
        } else {
            // state mismatch should rarely happen
            JOptionPane.showMessageDialog(this, "Undo failed: unexpected state.");
        }
    }

    private void runAutoSolver() {
        solverSteps.clear();
        Solver.generateSteps(numDisks, 'A', 'C', 'B', solverSteps);

        if (startTime == 0) {
            startTimer();
        }

        // animate auto-solver steps
        Timer timer = new Timer(300, null);
        timer.addActionListener(e -> {
            if (!solverSteps.isEmpty()) {
                String step = solverSteps.poll();
                String[] parts = step.split("->");
                if (parts.length == 2) {
                    makeMove(pegIndex(parts[0]), pegIndex(parts[1]));
                }
                repaint();
            } else {
                ((Timer) e.getSource()).stop();
                if (isSolved()) {
                    stopTimer();
                    playSound("Success.wav");
                    JOptionPane.showMessageDialog(GamePanel.this,
                            "Auto-solver finished in " + movesMade + " moves.\nTime: "
                            + ((System.currentTimeMillis() - startTime) / 1000) + "s");
                }
            }
        });

        timer.setInitialDelay(0);
        timer.start();
    }

    private void restartDialog() {
        String input = JOptionPane.showInputDialog(this, "Enter number of disks (1-" + MAX_DISKS + "):", numDisks);
        if (input == null) {
            return;
        }
        try {
            int n = Math.max(1, Math.min(MAX_DISKS, Integer.parseInt(input)));
            numDisks = n;
            initTowers(n);
            repaint();
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Invalid number. Keeping previous setting.");
        }
    }

    // helpers
    private int pegIndex(String name) {
        return switch (name) {
            case "A" ->
                0;
            case "B" ->
                1;
            case "C" ->
                2;
            default ->
                0;
        };
    }

    private String pegName(int i) {
        return switch (i) {
            case 0 ->
                "A";
            case 1 ->
                "B";
            case 2 ->
                "C";
            default ->
                "?";
        };
    }

    private void updateMoveLog() {
        // rebuild move log text
        StringBuilder sb = new StringBuilder();
        for (String s : moveLog) {
            sb.append(s).append("\n");
        }
        moveLogArea.setText(sb.toString());
        moveLogArea.setCaretPosition(moveLogArea.getDocument().getLength()); // scroll to bottom
    }

    private int getTowerClicked(int mouseX) {
        int totalWidth = getWidth();
        int usableWidth = totalWidth - MOVE_LOG_WIDTH - 30;
        int left = BASE_MARGIN;
        int towerSlot = usableWidth / 3;

        if (mouseX < left || mouseX > left + towerSlot * 3) {
            return -1;
        }

        int relativeX = mouseX - left;
        int index = Math.min(2, Math.max(0, relativeX / towerSlot));
        return index;
    }

    private boolean isSolved() {
        return towers[2].size() == numDisks;
    }

    private int minimalMoves(int n) {
        return (1 << n) - 1; // 2^n - 1
    }

    // -------- Painting --------
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        int panelW = getWidth();
        int panelH = getHeight();
        int usableWidth = panelW - MOVE_LOG_WIDTH - 30;
        int towerSlotWidth = usableWidth / 3;
        int poleCenterY = panelH - BASE_MARGIN;
        int poleTopY = poleCenterY - TOWER_POLE_HEIGHT;

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        for (int i = 0; i < 3; i++) {
            int centerX = BASE_MARGIN + towerSlotWidth * i + towerSlotWidth / 2;

            // Draw pole
            g2.setColor(Color.DARK_GRAY);
            g2.fillRect(centerX - 5, poleTopY, 10, TOWER_POLE_HEIGHT);

            // Base label
            g2.setColor(Color.BLACK);
            g2.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g2.drawString(pegName(i), centerX - 4, poleCenterY + 20);

            // Draw disks
            Stack<Integer> tower = towers[i];
            int towerSize = tower.size();

            for (int level = 0; level < towerSize; level++) {
                int disk = tower.get(level);
                int drawY = poleCenterY - DISK_HEIGHT * (level + 1);
                int maxDiskWidth = Math.max(40, towerSlotWidth - 40);
                int diskWidth = 30 + (disk * (maxDiskWidth - 30)) / numDisks;
                int drawX = centerX - diskWidth / 2;

                boolean isTop = (level == towerSize - 1);
                g2.setColor(selectedTower == i && isTop ? Color.RED
                        : new Color(Math.min(200, 50 + disk * 15),
                                Math.min(200, 100 + disk * 10),
                                Math.max(50, 200 - disk * 10))
                );

                g2.fillRoundRect(drawX, drawY, diskWidth, DISK_HEIGHT, 8, 8);
                g2.setColor(Color.BLACK);
                g2.drawRoundRect(drawX, drawY, diskWidth, DISK_HEIGHT, 8, 8);

                g2.setColor(Color.WHITE);
                g2.setFont(new Font("Arial", Font.BOLD, 12));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(String.valueOf(disk),
                        centerX - fm.stringWidth(String.valueOf(disk)) / 2,
                        drawY + DISK_HEIGHT / 2 + fm.getAscent() / 4);
            }
        }

        g2.dispose();
    }

    // -------- Timer code --------
    private void startTimer() {
        startTime = System.currentTimeMillis();
        if (gameTimer != null) {
            gameTimer.stop();
        }

        timerLabel.setText("Time: 0s");
        gameTimer = new Timer(1000, e -> {
            long elapsed = (System.currentTimeMillis() - startTime) / 1000;
            timerLabel.setText("Time: " + elapsed + "s");
        });
        gameTimer.start();
    }

    private void stopTimer() {
        if (gameTimer != null) {
            gameTimer.stop();
        }
    }

    // -------- Sound helper --------
    private void playSound(String filename) {
        try {
            File f = new File("sound/" + filename);
            if (!f.exists()) {
                return;

            }
            AudioInputStream audioIn = AudioSystem.getAudioInputStream(f);
            if (currentClip != null && currentClip.isRunning()) {
                currentClip.stop();
            }
            currentClip = AudioSystem.getClip();
            currentClip.open(audioIn);
            currentClip.start();
        } catch (Exception ex) {
            ex.printStackTrace(); // print errors but don't crash
        }
    }

    // -------- Inner utility classes --------
    static class Solver {

        // Recursive auto-solver: generates steps like "A->C"
        public static void generateSteps(int n, char from, char to, char aux, Queue<String> out) {
            out.clear();
            generateRecursive(n, from, to, aux, out);
        }

        private static void generateRecursive(int n, char from, char to, char aux, Queue<String> out) {
            if (n <= 0) {
                return;
            }
            generateRecursive(n - 1, from, aux, to, out);
            out.offer(from + "->" + to);
            generateRecursive(n - 1, aux, to, from, out);
        }
    }

    static class Move {

        final int from, to, disk;

        Move(int from, int to, int disk) {
            this.from = from;
            this.to = to;
            this.disk = disk;
        }
    }
}
