package com.cburch.logisim.gui.main;

import com.cburch.logisim.fpga.loongsim.FpgaBuildSummary;
import com.cburch.logisim.fpga.loongsim.FpgaBuildSummary.ClockTiming;
import com.cburch.logisim.fpga.loongsim.FpgaBuildSummary.CriticalPathStep;
import com.cburch.logisim.fpga.loongsim.FpgaBuildSummary.ModuleStat;
import com.cburch.logisim.prefs.AppPreferences;
import com.cburch.logisim.util.ApplicationIcon;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Modal dialog displaying per-subcircuit Yosys resource stats and nextpnr critical path hops. */
final class FpgaBuildDetailsDialog extends JDialog {
  private static final long serialVersionUID = 1L;
  private static final Color NAVY = new Color(17, 24, 39);
  private static final Color MUTED = new Color(100, 116, 139);
  private static final Color BORDER = new Color(226, 232, 240);
  private static final Color SURFACE = new Color(248, 250, 252);
  private static final Color HOT_BG = new Color(254, 243, 199);
  private static final Color HOT_FG = new Color(180, 83, 9);

  FpgaBuildDetailsDialog(Window owner, FpgaBuildSummary summary) {
    super(owner, "LoongSim · 综合资源与关键路径详情", ModalityType.APPLICATION_MODAL);
    ApplicationIcon.attach(this);
    setMinimumSize(new Dimension(AppPreferences.getScaled(760), AppPreferences.getScaled(480)));
    setSize(AppPreferences.getScaled(940), AppPreferences.getScaled(600));
    setLocationRelativeTo(owner);

    JPanel root = new JPanel(new BorderLayout(0, 12));
    root.setBackground(SURFACE);
    root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

    JTabbedPane tabs = new JTabbedPane();
    tabs.setFont(tabs.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(13f)));
    tabs.addTab("子电路资源统计", buildModulesTab(summary));
    tabs.addTab("关键路径链路", buildCriticalPathTab(summary));
    root.add(tabs, BorderLayout.CENTER);

    JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
    footer.setOpaque(false);
    JButton close = new JButton("关闭");
    close.setFocusable(false);
    close.addActionListener(e -> dispose());
    footer.add(close);
    root.add(footer, BorderLayout.SOUTH);

    setContentPane(root);
  }

  private JPanel buildModulesTab(FpgaBuildSummary summary) {
    JPanel panel = new JPanel(new BorderLayout(0, 10));
    panel.setBackground(Color.WHITE);
    panel.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));

    JLabel chipBanner = new JLabel("芯片最终占用（XC7A200T）： " + summary.formatResourceSummary());
    chipBanner.setForeground(NAVY);
    chipBanner.setFont(chipBanner.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(12f)));
    chipBanner.setOpaque(true);
    chipBanner.setBackground(SURFACE);
    chipBanner.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createLineBorder(BORDER),
        BorderFactory.createEmptyBorder(8, 12, 8, 12)));
    panel.add(chipBanner, BorderLayout.NORTH);

    List<ModuleStat> modules = summary.getModuleStats();
    if (modules.isEmpty()) {
      JLabel empty = new JLabel("未找到子电路统计文件（yosys-stats.json），重新点击“2. 生成位流”后即可查看。",
          SwingConstants.CENTER);
      empty.setForeground(MUTED);
      panel.add(empty, BorderLayout.CENTER);
    } else {
      String[] cols = {"模块名称", "分类", "逻辑单元", "寄存器/FF", "子模块", "导线 (位宽)", "存储器", "主要单元构成"};
      DefaultTableModel model = new DefaultTableModel(cols, 0) {
        private static final long serialVersionUID = 1L;
        @Override public boolean isCellEditable(int row, int column) { return false; }
      };
      for (ModuleStat m : modules) {
        model.addRow(new Object[] {
            m.getModuleName(),
            m.isBoardWrapper() ? "板卡/时钟封装" : "电路模块",
            m.getCells(),
            m.getFlipFlops(),
            m.getSubmodules(),
            m.getWires() + " (" + m.getWireBits() + " bit)",
            m.getMemories() > 0 ? m.getMemories() + " (" + m.getMemoryBits() + " bit)" : "0",
            m.formatTopCellTypes()
        });
      }
      JTable table = new JTable(model);
      styleTable(table);
      table.getColumnModel().getColumn(0).setPreferredWidth(170);
      table.getColumnModel().getColumn(1).setPreferredWidth(100);
      table.getColumnModel().getColumn(2).setPreferredWidth(70);
      table.getColumnModel().getColumn(3).setPreferredWidth(80);
      table.getColumnModel().getColumn(4).setPreferredWidth(60);
      table.getColumnModel().getColumn(5).setPreferredWidth(100);
      table.getColumnModel().getColumn(6).setPreferredWidth(80);
      table.getColumnModel().getColumn(7).setPreferredWidth(220);
      panel.add(new JScrollPane(table), BorderLayout.CENTER);
    }

    JLabel note = new JLabel("说明：子电路统计采自 Yosys 展平前的 RTL 模块结构，顶部 LUT/FF 总量为布局布线后的最终硬件占用。");
    note.setForeground(MUTED);
    note.setFont(note.getFont().deriveFont(AppPreferences.getScaled(11.5f)));
    panel.add(note, BorderLayout.SOUTH);
    return panel;
  }

  private JPanel buildCriticalPathTab(FpgaBuildSummary summary) {
    JPanel panel = new JPanel(new BorderLayout(0, 10));
    panel.setBackground(Color.WHITE);
    panel.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));

    List<CriticalPathStep> steps = summary.getCriticalPathSteps();
    if (summary.isCombinationalOnly() || steps.isEmpty()) {
      JLabel empty = new JLabel("当前电路无时钟关键路径数据（纯组合逻辑电路或未生成关键路径报告）。",
          SwingConstants.CENTER);
      empty.setForeground(MUTED);
      panel.add(empty, BorderLayout.CENTER);
      return panel;
    }

    ClockTiming worst = summary.getWorstClock();
    double total = Math.max(0.0001, summary.getTotalDelayNs());
    double logicPct = summary.getLogicDelayNs() * 100.0 / total;
    double routePct = summary.getRoutingDelayNs() * 100.0 / total;
    String domain = summary.getCriticalPathFrom().isEmpty()
        ? worst.getClockName()
        : summary.getCriticalPathFrom() + " → " + summary.getCriticalPathTo();
    String headerText = String.format(Locale.US,
        "<html><b>时钟域：</b>%s &nbsp;&nbsp;|&nbsp;&nbsp; <b>Fmax：</b>%.2f MHz（约束 %.1f MHz）"
            + "<br><b>总延迟：</b>%.2f ns（逻辑 %.2f ns / %.0f%% &nbsp;·&nbsp; 布线 %.2f ns / %.0f%%）</html>",
        domain, worst.getAchievedMHz(), worst.getConstraintMHz(),
        summary.getTotalDelayNs(), summary.getLogicDelayNs(), logicPct,
        summary.getRoutingDelayNs(), routePct);
    JLabel header = new JLabel(headerText);
    header.setForeground(NAVY);
    header.setOpaque(true);
    header.setBackground(SURFACE);
    header.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createLineBorder(BORDER),
        BorderFactory.createEmptyBorder(8, 12, 8, 12)));
    panel.add(header, BorderLayout.NORTH);

    String[] cols = {"跳数", "类型", "本跳延迟 (ns)", "累计延迟 (ns)", "占比", "信号 / 目标单元", "芯片坐标"};
    DefaultTableModel model = new DefaultTableModel(cols, 0) {
      private static final long serialVersionUID = 1L;
      @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    for (CriticalPathStep step : steps) {
      double pct = step.getDelayNs() * 100.0 / total;
      model.addRow(new Object[] {
          step.getStepIndex(),
          step.getTypeLabel(),
          String.format(Locale.US, "%.3f", step.getDelayNs()),
          String.format(Locale.US, "%.3f", step.getCumulativeNs()),
          String.format(Locale.US, "%.1f%%", pct),
          step.getDisplayTarget(),
          step.getLocation().isEmpty() ? "—" : step.getLocation()
      });
    }
    JTable table = new JTable(model);
    styleTable(table);
    table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
      private static final long serialVersionUID = 1L;
      @Override
      public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
          boolean hasFocus, int row, int column) {
        Component c = super.getTableCellRendererComponent(tbl, value, isSelected, hasFocus, row, column);
        if (!isSelected && row >= 0 && row < steps.size()) {
          double pct = steps.get(row).getDelayNs() * 100.0 / total;
          if (pct >= 20.0) {
            c.setBackground(HOT_BG);
            c.setForeground(HOT_FG);
          } else {
            c.setBackground(Color.WHITE);
            c.setForeground(NAVY);
          }
        }
        return c;
      }
    });
    table.getColumnModel().getColumn(0).setPreferredWidth(45);
    table.getColumnModel().getColumn(1).setPreferredWidth(85);
    table.getColumnModel().getColumn(2).setPreferredWidth(95);
    table.getColumnModel().getColumn(3).setPreferredWidth(95);
    table.getColumnModel().getColumn(4).setPreferredWidth(60);
    table.getColumnModel().getColumn(5).setPreferredWidth(390);
    table.getColumnModel().getColumn(6).setPreferredWidth(85);
    panel.add(new JScrollPane(table), BorderLayout.CENTER);

    JLabel note = new JLabel("说明：高亮行表示单跳延迟占比 ≥ 20% 的主要瓶颈，可用于定位长组合逻辑或跨区布线延迟。");
    note.setForeground(MUTED);
    note.setFont(note.getFont().deriveFont(AppPreferences.getScaled(11.5f)));
    panel.add(note, BorderLayout.SOUTH);
    return panel;
  }

  private static void styleTable(JTable table) {
    table.setRowHeight(AppPreferences.getScaled(26));
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setFont(table.getFont().deriveFont(AppPreferences.getScaled(12f)));
  }
}
