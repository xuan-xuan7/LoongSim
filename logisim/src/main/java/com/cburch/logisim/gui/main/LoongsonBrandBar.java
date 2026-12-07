package com.cburch.logisim.gui.main;

import com.cburch.logisim.Main;
import com.cburch.logisim.prefs.AppPreferences;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URL;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** LoongSim brand header compatible with Java 11. */
final class LoongsonBrandBar extends JPanel {
  private static final long serialVersionUID = 1L;
  private static final Color SURFACE = new Color(250, 251, 253);
  private static final Color INK = new Color(25, 36, 53);
  private static final Color BORDER = new Color(221, 226, 234);
  private static final Color DIVIDER = new Color(209, 217, 228);
  private static final Color RED = new Color(218, 30, 42);
  private FpgaWorkbench workbench;

  void disposeWorkbench() {
    if (workbench != null) {
      workbench.dispose();
      workbench = null;
    }
  }

  private static final class HiDpiLogoComponent extends JComponent {
    private static final long serialVersionUID = 1L;
    private final BufferedImage source;
    private BufferedImage cachedScaled;
    private int cachedW;
    private int cachedH;

    HiDpiLogoComponent(BufferedImage source, int logicalHeight) {
      this.source = source;
      int logicalWidth = Math.max(1, Math.round((float) source.getWidth() * logicalHeight / source.getHeight()));
      Dimension size = new Dimension(logicalWidth, logicalHeight);
      setPreferredSize(size);
      setMinimumSize(size);
      setMaximumSize(size);
      setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
      int w = getWidth();
      int h = getHeight();
      if (w <= 0 || h <= 0) {
        return;
      }
      Graphics2D g2 = (Graphics2D) g.create();
      AffineTransform tx = g2.getTransform();
      double scaleX = Math.max(1.0, Math.abs(tx.getScaleX()));
      double scaleY = Math.max(1.0, Math.abs(tx.getScaleY()));
      int physW = Math.max(1, (int) Math.round(w * scaleX));
      int physH = Math.max(1, (int) Math.round(h * scaleY));

      if (cachedScaled == null || cachedW != physW || cachedH != physH) {
        cachedScaled = downscaleProgressive(source, physW, physH);
        cachedW = physW;
        cachedH = physH;
      }

      g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g2.drawImage(cachedScaled, 0, 0, w, h, null);
      g2.dispose();
    }

    private static BufferedImage downscaleProgressive(BufferedImage src, int targetW, int targetH) {
      BufferedImage current = src;
      int w = src.getWidth();
      int h = src.getHeight();
      while (w / 2 >= targetW && h / 2 >= targetH) {
        w = Math.max(targetW, w / 2);
        h = Math.max(targetH, h / 2);
        current = drawScaledStep(current, w, h);
      }
      if (w != targetW || h != targetH) {
        current = drawScaledStep(current, targetW, targetH);
      }
      return current;
    }

    private static BufferedImage drawScaledStep(BufferedImage src, int w, int h) {
      BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g2 = dst.createGraphics();
      g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g2.drawImage(src, 0, 0, w, h, null);
      g2.dispose();
      return dst;
    }
  }

  LoongsonBrandBar(final Frame owner) {
    super(new BorderLayout());
    setOpaque(false);
    setBorder(BorderFactory.createEmptyBorder(9, 20, 8, 20));
    setPreferredSize(new Dimension(0, AppPreferences.getScaled(66)));

    JPanel identity = new JPanel();
    identity.setOpaque(false);
    identity.setLayout(new BoxLayout(identity, BoxLayout.X_AXIS));

    BufferedImage logoImage = loadLogoImage();
    if (logoImage != null) {
      HiDpiLogoComponent logo = new HiDpiLogoComponent(logoImage, AppPreferences.getScaled(38));
      logo.setAlignmentY(CENTER_ALIGNMENT);
      identity.add(logo);
    } else {
      JLabel mark = new JLabel("LOONGSON");
      mark.setForeground(RED);
      mark.setFont(mark.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(17f)));
      mark.setAlignmentY(CENTER_ALIGNMENT);
      identity.add(mark);
    }

    identity.add(Box.createHorizontalStrut(AppPreferences.getScaled(14)));
    JPanel divider = new JPanel();
    divider.setOpaque(true);
    divider.setBackground(DIVIDER);
    Dimension dividerSize = new Dimension(1, AppPreferences.getScaled(34));
    divider.setPreferredSize(dividerSize);
    divider.setMinimumSize(dividerSize);
    divider.setMaximumSize(dividerSize);
    divider.setAlignmentY(CENTER_ALIGNMENT);
    identity.add(divider);
    identity.add(Box.createHorizontalStrut(AppPreferences.getScaled(14)));

    JPanel titles = new JPanel();
    titles.setOpaque(false);
    titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
    titles.setAlignmentY(CENTER_ALIGNMENT);

    JLabel title = new JLabel("龙芯数字逻辑实验平台");
    title.setForeground(INK);
    title.setFont(title.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(17f)));
    title.setAlignmentX(LEFT_ALIGNMENT);

    JLabel version = new JLabel("LoongSim v" + Main.LOONGSIM_VERSION_NAME);
    version.setOpaque(false);
    version.setForeground(RED);
    version.setFont(version.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(12.5f)));
    version.setAlignmentX(LEFT_ALIGNMENT);

    titles.add(title);
    titles.add(Box.createVerticalStrut(2));
    titles.add(version);
    identity.add(titles);
    add(identity, BorderLayout.WEST);

    JPanel actions = new JPanel();
    actions.setOpaque(false);
    actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
    JButton fpgaButton = new JButton("FPGA 实现");
    fpgaButton.setForeground(Color.WHITE);
    fpgaButton.setBackground(RED);
    fpgaButton.setFocusable(false);
    fpgaButton.setBorder(BorderFactory.createEmptyBorder(6, 13, 6, 13));
    fpgaButton.addActionListener(event -> {
      if (workbench == null || !workbench.isDisplayable()) workbench = new FpgaWorkbench(owner);
      workbench.showWorkbench();
    });
    actions.add(fpgaButton);
    add(actions, BorderLayout.EAST);
  }

  private static BufferedImage loadLogoImage() {
    URL logoUrl = LoongsonBrandBar.class.getResource("/resources/logisim/img/loong-edu.png");
    if (logoUrl == null) {
      return null;
    }
    try {
      return ImageIO.read(logoUrl);
    } catch (IOException ex) {
      return null;
    }
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    Graphics2D g = (Graphics2D) graphics.create();
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    g.setColor(SURFACE);
    g.fillRect(0, 0, getWidth(), getHeight());
    g.setColor(BORDER);
    g.fillRect(0, getHeight() - AppPreferences.getScaled(2), getWidth(), AppPreferences.getScaled(1));
    g.setColor(RED);
    g.fillRect(0, getHeight() - AppPreferences.getScaled(1), getWidth(), AppPreferences.getScaled(1));
    g.dispose();
    super.paintComponent(graphics);
  }
}
