package com.cburch.logisim.gui.main;

import com.cburch.logisim.circuit.Simulator;
import com.cburch.logisim.circuit.SimulatorEvent;
import com.cburch.logisim.circuit.SimulatorListener;
import com.cburch.logisim.fpga.loongsim.FpgaResourcePosition;
import com.cburch.logisim.fpga.loongsim.FpgaTargetPlatform;
import com.cburch.logisim.fpga.loongsim.LoongSimBoardCatalog.Area;
import com.cburch.logisim.fpga.loongsim.VirtualBoardModel;
import com.cburch.logisim.prefs.AppPreferences;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.util.ApplicationIcon;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.WindowConstants;

/** Non-modal virtual FPGA board window for interactive pre-synthesis emulation. */
final class VirtualBoardFrame extends JFrame {
  private static final long serialVersionUID = 1L;
  private static final Color NAVY = new Color(17, 24, 39);
  private static final Color SURFACE = new Color(248, 250, 252);
  private static final Color BORDER = new Color(226, 232, 240);
  private static final Color MUTED = new Color(100, 116, 139);
  private static final Color RED = new Color(220, 38, 38);
  private static final Color LED_ON = new Color(239, 68, 68);
  private static final Color LED_GLOW = new Color(254, 202, 202, 160);
  private static final Color LED_OFF = new Color(51, 65, 85, 190);
  private static final Color SWITCH_ON = new Color(22, 163, 74);
  private static final Color SWITCH_OFF = new Color(71, 85, 105);
  private static final Color SEG_ON = new Color(239, 68, 68);
  private static final Color SEG_OFF = new Color(69, 10, 10, 120);

  private final Project project;
  private final Simulator simulator;
  private final VirtualBoardModel model;
  private final FpgaTargetPlatform platform;
  private final BoardCanvas canvas;
  private final JToggleButton clockToggle = new JToggleButton("运行时钟");
  private final JLabel freqLabel = new JLabel();
  private final TickCounter tickCounter = new TickCounter();
  private final javax.swing.Timer freqRefreshTimer;
  private static final long REPAINT_INTERVAL_NANOS = 33_000_000L; // ~30 FPS
  private final AtomicBoolean repaintPending = new AtomicBoolean(false);
  private final AtomicBoolean repaintDirty = new AtomicBoolean(false);
  private final AtomicBoolean resetInputsAfterReset = new AtomicBoolean(false);
  private final AtomicBoolean virtualBoardModeActive = new AtomicBoolean(false);
  private final javax.swing.Timer trailingRepaintTimer;
  private volatile boolean disposed = false;
  private volatile long lastRepaintNanos = 0L;

  private void scheduleBoardRepaint() {
    if (disposed) return;
    long now = System.nanoTime();
    if (now - lastRepaintNanos >= REPAINT_INTERVAL_NANOS
        && repaintPending.compareAndSet(false, true)) {
      SwingUtilities.invokeLater(
          () -> {
            try {
              if (!disposed) {
                lastRepaintNanos = System.nanoTime();
                repaintDirty.set(false);
                canvas.repaint();
              }
            } finally {
              repaintPending.set(false);
            }
          });
      return;
    }
    repaintDirty.set(true);
    if (repaintPending.compareAndSet(false, true)) {
      SwingUtilities.invokeLater(
          () -> {
            try {
              if (!disposed && repaintDirty.get() && !trailingRepaintTimer.isRunning()) {
                trailingRepaintTimer.restart();
              }
            } finally {
              repaintPending.set(false);
            }
          });
    }
  }

  private final SimulatorListener simListener = new SimulatorListener() {
    @Override
    public void propagationCompleted(SimulatorEvent e) {
      tickCounter.propagationCompleted(e);
      if (resetInputsAfterReset.compareAndSet(true, false)) {
        model.resetInputs();
        if (simulator != null) {
          simulator.requestPropagate();
        }
      }
      scheduleBoardRepaint();
    }

    @Override
    public void simulatorStateChanged(SimulatorEvent e) {
      tickCounter.simulatorStateChanged(e);
      SwingUtilities.invokeLater(() -> {
        syncClockControls();
        canvas.repaint();
      });
    }

    @Override
    public void tickCompleted(SimulatorEvent e) {
      tickCounter.tickCompleted(e);
      scheduleBoardRepaint();
    }
  };

  VirtualBoardFrame(java.awt.Window owner, Project project, VirtualBoardModel model) {
    super("LoongSim · 虚拟实验箱仿真 — " + model.getPlatform().boardTitle());
    ApplicationIcon.attach(this);
    this.project = project;
    this.simulator = project == null ? null : project.getSimulator();
    this.model = model;
    this.platform = model.getPlatform();
    this.canvas = new BoardCanvas();
    this.trailingRepaintTimer =
        new javax.swing.Timer(
            33,
            e -> {
              if (!disposed && repaintDirty.compareAndSet(true, false)) {
                lastRepaintNanos = System.nanoTime();
                canvas.repaint();
              }
            });
    this.trailingRepaintTimer.setRepeats(false);

    setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    setMinimumSize(new Dimension(AppPreferences.getScaled(860), AppPreferences.getScaled(560)));
    setSize(AppPreferences.getScaled(1040), AppPreferences.getScaled(700));
    setLocationRelativeTo(owner);

    JPanel root = new JPanel(new BorderLayout());
    root.setBackground(SURFACE);
    root.add(buildToolbar(), BorderLayout.NORTH);
    root.add(canvas, BorderLayout.CENTER);
    setContentPane(root);

    if (simulator != null) {
      simulator.addSimulatorListener(simListener);
      simulator.setIsTicking(false);
      if (!simulator.isRunning()) {
        simulator.setIsRunning(true);
      }
      resetInputsAfterReset.set(true);
      simulator.requestReset();
    }
    if (virtualBoardModeActive.compareAndSet(false, true)) {
      Canvas.enterVirtualBoardMode(project);
    }
    freqRefreshTimer = new javax.swing.Timer(500, e -> updateFrequencyLabel());
    freqRefreshTimer.start();
    syncClockControls();
  }

  private JPanel buildToolbar() {
    JPanel bar = new JPanel(new BorderLayout(12, 6));
    bar.setBackground(Color.WHITE);
    bar.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
        BorderFactory.createEmptyBorder(10, 16, 10, 16)));

    JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
    left.setOpaque(false);
    JLabel badge = new JLabel(platform.boardTitle());
    badge.setOpaque(true);
    badge.setBackground(new Color(255, 235, 238));
    badge.setForeground(new Color(153, 27, 27));
    badge.setFont(badge.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(13f)));
    badge.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
    left.add(badge);

    clockToggle.setFocusable(false);
    clockToggle.addActionListener(e -> {
      if (simulator != null) {
        if (!simulator.isRunning()) simulator.setIsRunning(true);
        simulator.setIsTicking(clockToggle.isSelected());
      }
    });
    JButton stepBtn = new JButton("单步时钟");
    stepBtn.setFocusable(false);
    stepBtn.addActionListener(e -> {
      if (simulator != null) {
        if (!simulator.isRunning()) simulator.setIsRunning(true);
        simulator.tick(2);
      }
    });
    freqLabel.setForeground(MUTED);
    freqLabel.setFont(freqLabel.getFont().deriveFont(AppPreferences.getScaled(12f)));
    JButton resetBtn = new JButton("重置电路");
    resetBtn.setFocusable(false);
    resetBtn.addActionListener(e -> {
      if (simulator != null) {
        if (!simulator.isRunning()) simulator.setIsRunning(true);
        resetInputsAfterReset.set(true);
        simulator.requestReset();
      } else {
        model.resetInputs();
        canvas.repaint();
      }
    });

    left.add(clockToggle);
    left.add(stepBtn);
    left.add(resetBtn);
    left.add(freqLabel);
    bar.add(left, BorderLayout.WEST);

    JLabel hint = new JLabel("点击开关翻转电平，按住按钮输入高电平；未映射外设呈灰暗状态");
    hint.setForeground(MUTED);
    hint.setFont(hint.getFont().deriveFont(AppPreferences.getScaled(12f)));
    bar.add(hint, BorderLayout.EAST);
    return bar;
  }

  private void syncClockControls() {
    if (simulator == null) return;
    boolean ticking = simulator.isTicking();
    clockToggle.setSelected(ticking);
    clockToggle.setText(ticking ? "暂停时钟" : "运行时钟");
    updateFrequencyLabel();
  }

  private void updateFrequencyLabel() {
    if (simulator == null) return;
    String target = formatFrequency(simulator.getTickFrequency());
    if (simulator.isTicking()) {
      String measured = tickCounter.getTickRate();
      if (measured != null && !measured.isEmpty()) {
        freqLabel.setText("设定: " + target + " · 实测: " + measured);
      } else {
        freqLabel.setText("设定: " + target + " · 实测: 统计中...");
      }
    } else {
      tickCounter.clear();
      freqLabel.setText("设定: " + target + " · 已暂停");
    }
  }

  private static String formatFrequency(double hz) {
    if (hz >= 1000.0) {
      double khz = hz / 1000.0;
      if (Math.abs(khz - Math.rint(khz)) < 0.05) {
        return Math.round(khz) + " kHz";
      }
      return String.format(java.util.Locale.ROOT, "%.1f kHz", khz);
    }
    if (Math.abs(hz - Math.rint(hz)) < 0.01) {
      return Math.round(hz) + " Hz";
    }
    return String.format(java.util.Locale.ROOT, "%.2f Hz", hz);
  }

  @Override
  public void dispose() {
    disposed = true;
    if (trailingRepaintTimer != null) {
      trailingRepaintTimer.stop();
    }
    if (freqRefreshTimer != null) {
      freqRefreshTimer.stop();
    }
    tickCounter.clear();
    if (simulator != null) {
      simulator.removeSimulatorListener(simListener);
    }
    if (virtualBoardModeActive.compareAndSet(true, false)) {
      Canvas.exitVirtualBoardMode(project);
      if (project != null && project.getFrame() != null) {
        project.getFrame().getCanvas().repaint();
      }
    }
    super.dispose();
  }

  private Image loadBoardImage() {
    java.net.URL bundled = getClass().getResource(platform.boardImageClasspath());
    if (bundled != null) return new ImageIcon(bundled).getImage();
    Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
    for (int i = 0; i < 8 && current != null; i++) {
      Path candidate = current.resolve(platform.boardImageRelativePath()).normalize();
      if (candidate.toFile().isFile()) return new ImageIcon(candidate.toString()).getImage();
      current = current.getParent();
    }
    return null;
  }

  private final class BoardCanvas extends JPanel {
    private static final long serialVersionUID = 1L;
    private final Image image;
    private final Map<String, FpgaResourcePosition> resourcePositions = new LinkedHashMap<>();
    private final List<String> inputResourceIds = new ArrayList<>();
    private final List<String> ledResourceIds = new ArrayList<>();
    private String pressedResourceId;
    private String hoveredResourceId;
    private int imgOriginX;
    private int imgOriginY;
    private double imgScale = 1.0;
    private BufferedImage cachedBoardImage;
    private int cachedImgW;
    private int cachedImgH;

    BoardCanvas() {
      this.image = loadBoardImage();
      setBackground(new Color(241, 245, 249));
      ToolTipManager.sharedInstance().registerComponent(this);
      initResources();

      MouseAdapter mouse = new MouseAdapter() {
        @Override
        public void mousePressed(MouseEvent e) {
          String hit = hitTestInput(e.getX(), e.getY());
          if (hit == null || !model.isMapped(hit)) return;
          if (model.isMomentaryInput(hit)) {
            pressedResourceId = hit;
            model.setInput(hit, true);
          } else {
            model.toggleInput(hit);
          }
          repaint();
        }

        @Override
        public void mouseReleased(MouseEvent e) {
          releasePressed();
        }

        @Override
        public void mouseExited(MouseEvent e) {
          releasePressed();
          hoveredResourceId = null;
          setCursor(Cursor.getDefaultCursor());
        }

        @Override
        public void mouseMoved(MouseEvent e) {
          String hit = hitTestAny(e.getX(), e.getY());
          if (!java.util.Objects.equals(hit, hoveredResourceId)) {
            hoveredResourceId = hit;
            setCursor(hit != null && model.isMapped(hit) && isInputResource(hit)
                ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                : Cursor.getDefaultCursor());
            repaint();
          }
        }
      };
      addMouseListener(mouse);
      addMouseMotionListener(mouse);
    }

    private void releasePressed() {
      if (pressedResourceId != null) {
        model.setInput(pressedResourceId, false);
        pressedResourceId = null;
        repaint();
      }
    }

    private void initResources() {
      if (platform.isRemote()) {
        for (int i = 31; i >= 0; i--) addResource("dip_sw[" + i + "]", true, false);
        addResource("reset_btn", true, false);
        addResource("clock_btn", true, false);
        for (int i = 3; i >= 0; i--) addResource("touch_btn[" + i + "]", true, false);
        for (int i = 15; i >= 0; i--) addResource("leds[" + i + "]", false, true);
        for (int i = 0; i < 2; i++) addResource("digit[" + i + "]", false, false);
      } else {
        for (int i = 7; i >= 0; i--) addResource("switch[" + i + "]", true, false);
        addResource("resetn", true, false);
        for (int i = 0; i < 2; i++) addResource("btn_step[" + i + "]", true, false);
        for (int i = 0; i < 16; i++) addResource("keypad[" + i + "]", true, false);
        for (int i = 15; i >= 0; i--) addResource("led[" + i + "]", false, true);
        for (int i = 0; i < 8; i++) addResource("digit[" + i + "]", false, false);
      }
    }

    private void addResource(String id, boolean isInput, boolean isLed) {
      FpgaResourcePosition pos = FpgaResourcePosition.forResource(id, platform);
      if (pos == null) return;
      resourcePositions.put(id, pos);
      if (isInput) inputResourceIds.add(id);
      if (isLed) ledResourceIds.add(id);
    }

    private boolean isInputResource(String id) {
      return inputResourceIds.contains(id);
    }

    private Rectangle2D.Double scaledRect(FpgaResourcePosition pos) {
      return new Rectangle2D.Double(
          imgOriginX + pos.getX() * imgScale,
          imgOriginY + pos.getY() * imgScale,
          Math.max(8, pos.getWidth() * imgScale),
          Math.max(8, pos.getHeight() * imgScale));
    }

    private String hitTestInput(int mx, int my) {
      for (String id : inputResourceIds) {
        FpgaResourcePosition pos = resourcePositions.get(id);
        if (pos != null && scaledRect(pos).contains(mx, my)) return id;
      }
      return null;
    }

    private String hitTestAny(int mx, int my) {
      for (Map.Entry<String, FpgaResourcePosition> entry : resourcePositions.entrySet()) {
        if (scaledRect(entry.getValue()).contains(mx, my)) return entry.getKey();
      }
      return null;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
      String id = hitTestAny(e.getX(), e.getY());
      if (id == null) return null;
      FpgaResourcePosition pos = resourcePositions.get(id);
      String name = pos != null ? pos.getLabel() : id;
      if (!model.isMapped(id)) {
        return name + "（未映射）";
      }
      String portLabel = model.getPortLabel(id);
      String suffix = "";
      if (isInputResource(id)) {
        suffix = " · 当前: " + (model.isInputHigh(id) ? "1" : "0");
      } else if (ledResourceIds.contains(id)) {
        suffix = " · 状态: " + (model.isLedLit(id) ? "亮" : "灭");
      }
      return name + (portLabel.isEmpty() ? "" : " · " + portLabel) + suffix;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      super.paintComponent(graphics);
      Graphics2D g = (Graphics2D) graphics.create();
      try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int pad = 16;
        double availW = Math.max(100, getWidth() - pad * 2);
        double availH = Math.max(100, getHeight() - pad * 2);
        imgScale = Math.min(availW / platform.boardImageWidth(), availH / platform.boardImageHeight());
        imgScale = Math.max(0.05, imgScale);
        int imgW = (int) Math.round(platform.boardImageWidth() * imgScale);
        int imgH = (int) Math.round(platform.boardImageHeight() * imgScale);
        imgOriginX = (getWidth() - imgW) / 2;
        imgOriginY = (getHeight() - imgH) / 2;

        if (image != null) {
          if (cachedBoardImage == null || cachedImgW != imgW || cachedImgH != imgH) {
            BufferedImage scaled = new BufferedImage(imgW, imgH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D sg = scaled.createGraphics();
            sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            sg.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            sg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            sg.drawImage(image, 0, 0, imgW, imgH, this);
            sg.dispose();
            cachedBoardImage = scaled;
            cachedImgW = imgW;
            cachedImgH = imgH;
          }
          g.drawImage(cachedBoardImage, imgOriginX, imgOriginY, null);
        } else {
          g.setColor(Color.WHITE);
          g.fillRoundRect(imgOriginX, imgOriginY, imgW, imgH, 12, 12);
          g.setColor(NAVY);
          g.drawString("未找到板卡图片，仍可直接点击外设区域交互仿真", imgOriginX + 24, imgOriginY + 36);
        }

        for (String id : inputResourceIds) {
          drawInputOverlay(g, id, resourcePositions.get(id));
        }
        for (String id : ledResourceIds) {
          drawLedOverlay(g, id, resourcePositions.get(id));
        }
        int digits = platform.displayCount();
        for (int i = 0; i < digits; i++) {
          String id = "digit[" + i + "]";
          FpgaResourcePosition pos = resourcePositions.get(id);
          if (pos != null) drawDigitOverlay(g, i, pos);
        }
      } finally {
        g.dispose();
      }
    }

    private void drawInputOverlay(Graphics2D g, String id, FpgaResourcePosition pos) {
      if (pos == null) return;
      Rectangle2D.Double r = scaledRect(pos);
      int x = (int) Math.round(r.x);
      int y = (int) Math.round(r.y);
      int w = (int) Math.round(r.width);
      int h = (int) Math.round(r.height);
      boolean mapped = model.isMapped(id);
      if (!mapped) {
        g.setColor(new Color(15, 23, 42, 95));
        g.fillRoundRect(x + 1, y + 1, Math.max(4, w - 2), Math.max(4, h - 2), 4, 4);
        return;
      }
      boolean high = model.isInputHigh(id);
      boolean hovered = id.equals(hoveredResourceId);
      if (pos.getArea() == Area.SWITCH) {
        g.setColor(high ? new Color(22, 163, 74, 130) : new Color(51, 65, 85, 110));
        g.fillRoundRect(x + 1, y + 1, Math.max(4, w - 2), Math.max(4, h - 2), 4, 4);
        int knobH = Math.max(6, h / 2 - 2);
        int knobY = high ? y + 2 : y + h - knobH - 2;
        g.setColor(high ? SWITCH_ON : SWITCH_OFF);
        g.fillRoundRect(x + 2, knobY, Math.max(4, w - 4), knobH, 3, 3);
      } else {
        g.setColor(high ? new Color(239, 68, 68, 175) : new Color(37, 99, 235, 70));
        g.fillRoundRect(x + 1, y + 1, Math.max(4, w - 2), Math.max(4, h - 2), 6, 6);
      }
      g.setStroke(new BasicStroke(hovered ? 2.5f : 1.5f));
      g.setColor(hovered ? Color.YELLOW : (high ? Color.WHITE : new Color(191, 219, 254)));
      g.drawRoundRect(x + 1, y + 1, Math.max(4, w - 2), Math.max(4, h - 2), 4, 4);
    }

    private void drawLedOverlay(Graphics2D g, String id, FpgaResourcePosition pos) {
      if (pos == null) return;
      Rectangle2D.Double r = scaledRect(pos);
      int d = (int) Math.max(8, Math.min(r.width - 2, r.height - 4));
      int cx = (int) Math.round(r.x + (r.width - d) / 2.0);
      int cy = (int) Math.round(r.y + (r.height - d) / 2.0);
      if (!model.isMapped(id)) {
        g.setColor(new Color(15, 23, 42, 110));
        g.fillOval(cx, cy, d, d);
        return;
      }
      boolean lit = model.isLedLit(id);
      if (lit) {
        g.setColor(LED_GLOW);
        g.fillOval(cx - 4, cy - 4, d + 8, d + 8);
        g.setColor(LED_ON);
        g.fillOval(cx, cy, d, d);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1.5f));
        g.drawOval(cx, cy, d, d);
      } else {
        g.setColor(LED_OFF);
        g.fillOval(cx, cy, d, d);
        g.setColor(new Color(148, 163, 184));
        g.setStroke(new BasicStroke(1f));
        g.drawOval(cx, cy, d, d);
      }
    }

    private void drawDigitOverlay(Graphics2D g, int digitIndex, FpgaResourcePosition pos) {
      Rectangle2D.Double r = scaledRect(pos);
      int x = (int) Math.round(r.x + 2);
      int y = (int) Math.round(r.y + 2);
      int w = (int) Math.max(12, Math.round(r.width - 4));
      int h = (int) Math.max(20, Math.round(r.height - 4));
      if (!model.hasDisplay(digitIndex)) {
        g.setColor(new Color(15, 23, 42, 110));
        g.fillRoundRect(x, y, w, h, 6, 6);
        return;
      }
      g.setColor(new Color(15, 23, 42, 215));
      g.fillRoundRect(x, y, w, h, 6, 6);
      boolean[] segs = model.getDisplaySegments(digitIndex);
      int padX = Math.max(4, w / 5);
      int padY = Math.max(5, h / 8);
      int left = x + padX;
      int right = x + w - padX;
      int top = y + padY;
      int bottom = y + h - padY;
      int midY = (top + bottom) / 2;
      float strokeW = Math.max(2.5f, Math.min(w, h) / 9f);
      g.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

      drawSeg(g, segs[0], left + 2, top, right - 2, top);           // a
      drawSeg(g, segs[1], right, top + 2, right, midY - 2);         // b
      drawSeg(g, segs[2], right, midY + 2, right, bottom - 2);      // c
      drawSeg(g, segs[3], left + 2, bottom, right - 2, bottom);     // d
      drawSeg(g, segs[4], left, midY + 2, left, bottom - 2);        // e
      drawSeg(g, segs[5], left, top + 2, left, midY - 2);           // f
      drawSeg(g, segs[6], left + 2, midY, right - 2, midY);         // g
    }

    private void drawSeg(Graphics2D g, boolean on, int x1, int y1, int x2, int y2) {
      g.setColor(on ? SEG_ON : SEG_OFF);
      g.drawLine(x1, y1, x2, y2);
    }
  }
}
