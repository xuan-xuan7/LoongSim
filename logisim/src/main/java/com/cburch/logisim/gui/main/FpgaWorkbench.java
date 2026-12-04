package com.cburch.logisim.gui.main;

import com.cburch.logisim.prefs.AppPreferences;
import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.fpga.loongsim.FpgaBuildSummary;
import com.cburch.logisim.fpga.loongsim.FpgaPort;
import com.cburch.logisim.fpga.loongsim.LoongSimFpgaFlow;
import com.cburch.logisim.fpga.loongsim.FpgaImplementation;
import com.cburch.logisim.fpga.loongsim.FpgaImplementation.CableSelection;
import com.cburch.logisim.fpga.loongsim.FpgaTargetPlatform;
import com.cburch.logisim.fpga.loongsim.FpgaToolchain;
import com.cburch.logisim.fpga.loongsim.LoongSimBoardCatalog;
import com.cburch.logisim.fpga.loongsim.VirtualBoardModel;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.proj.ProjectEvent;
import com.cburch.logisim.proj.ProjectListener;
import com.cburch.logisim.util.JFileChoosers;
import com.cburch.logisim.util.ApplicationIcon;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridLayout;
import java.awt.Window;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

/** Java 11 compatible LoongSim FPGA workflow window. */
final class FpgaWorkbench extends JFrame {
  private static final long serialVersionUID = 1L;
  private static final Color NAVY = new Color(17, 24, 39);
  private static final Color MUTED = new Color(100, 116, 139);
  private static final Color BORDER = new Color(226, 232, 240);
  private static final Color SURFACE = new Color(248, 250, 252);
  private static final Color RED = new Color(230, 0, 28);
  private final Window owner;
  private final JTextArea output = new JTextArea();
  private final JLabel mappingStatus = new JLabel("未映射");
  private final JLabel yosysStatus = new JLabel("等待端口映射");
  private final JLabel implementationStatus = new JLabel("等待端口映射");
  private final JButton mappingButton = new JButton("1. 端口映射");
  private final JButton emulateButton = new JButton("虚拟板卡仿真");
  private final JButton generateButton = new JButton("2. 生成位流");
  private final JButton detectButton = new JButton("检测设备");
  private final JButton programButton = new JButton("3. 下载到 FPGA");
  private final JPanel summaryPanel = new JPanel();
  private final JLabel summaryBadge = new JLabel();
  private final JLabel summaryTimingLabel = new JLabel();
  private final JLabel summaryResourceLabel = new JLabel();
  private final JButton detailsButton = new JButton("查看详情");
  private FpgaBuildSummary lastBuildSummary;
  private final JComboBox<FpgaTargetPlatform> targetSelector =
      new JComboBox<>(FpgaTargetPlatform.values());
  private JLabel step3TitleLabel;
  private JLabel step3DescLabel;
  private final JLabel boardCardValue = new JLabel();
  private final JLabel boardCardNote = new JLabel();
  private boolean busy;
  private boolean mappingComplete;
  private boolean synthesisComplete;
  private boolean bitstreamComplete;
  private boolean buildingBitstream;
  private volatile boolean designChanged;
  private volatile Thread exportThread;
  private Project sourceProject;
  private boolean listening;
  private final ProjectListener designListener = event -> {
    if (Thread.currentThread() == exportThread) return;
    int action = event.getAction();
    if (action == ProjectEvent.ACTION_START || action == ProjectEvent.ACTION_MERGE
        || action == ProjectEvent.UNDO_START || action == ProjectEvent.REDO_START
        || action == ProjectEvent.ACTION_SET_CURRENT || action == ProjectEvent.ACTION_SET_FILE) {
      invalidateDesign();
    }
  };
  private java.nio.file.Path lastProjectDirectory;
  private String lastTopModule;
  private String lastBitstreamName = "design.bit";
  private java.util.List<FpgaPort> lastPorts;
  private java.util.Map<String, String> lastMappings;
  private VirtualBoardFrame virtualBoardFrame;

  FpgaWorkbench(Window owner) {
    super("LoongSim · FPGA 实现");
    ApplicationIcon.attach(this);
    this.owner = owner;
    if (owner instanceof com.cburch.logisim.gui.main.Frame) {
      sourceProject = ((com.cburch.logisim.gui.main.Frame) owner).getProject();
    }
    setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    setMinimumSize(new Dimension(AppPreferences.getScaled(900), AppPreferences.getScaled(620)));
    setSize(AppPreferences.getScaled(1100), AppPreferences.getScaled(720));
    setContentPane(buildContent());
  }

  void showWorkbench() {
    if (!listening && sourceProject != null) {
      sourceProject.addProjectListener(designListener);
      listening = true;
    }
    if (!isVisible()) setLocationRelativeTo(owner);
    setVisible(true);
    toFront();
  }

  private JPanel buildContent() {
    JPanel root = new JPanel(new BorderLayout());
    root.setBackground(SURFACE);
    root.add(buildHeader(), BorderLayout.NORTH);
    root.add(buildSteps(), BorderLayout.WEST);
    root.add(buildWorkspace(), BorderLayout.CENTER);
    return root;
  }

  private JPanel buildHeader() {
    JPanel panel = new JPanel(new BorderLayout());
    panel.setBackground(Color.WHITE);
    panel.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
        BorderFactory.createEmptyBorder(16, 22, 16, 22)));
    JLabel title = new JLabel("FPGA 实现工作台");
    title.setForeground(NAVY);
    title.setFont(title.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(22f)));
    panel.add(title, BorderLayout.WEST);
    JPanel targetPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    targetPanel.setOpaque(true);
    targetPanel.setBackground(new Color(255, 235, 238));
    targetPanel.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
    JLabel targetLabel = new JLabel("目标器件");
    targetLabel.setForeground(new Color(117, 0, 16));
    targetSelector.setSelectedItem(FpgaTargetPlatform.LOONGSON_BOX);
    targetSelector.setFocusable(false);
    targetSelector.addActionListener(event -> applyTargetPlatform(true));
    targetPanel.add(targetLabel);
    targetPanel.add(targetSelector);
    panel.add(targetPanel, BorderLayout.EAST);
    return panel;
  }

  private JPanel buildSteps() {
    JPanel panel = new JPanel();
    panel.setBackground(NAVY);
    panel.setPreferredSize(new Dimension(AppPreferences.getScaled(220), 0));
    panel.setBorder(BorderFactory.createEmptyBorder(22, 18, 22, 18));
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    JLabel caption = new JLabel("从电路到 FPGA");
    caption.setForeground(Color.WHITE);
    caption.setFont(caption.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(14f)));
    panel.add(caption);
    panel.add(Box.createVerticalStrut(20));
    addStep(panel, "01  端口映射", "为电路的输入和输出端口，<br>指定要映射的实验箱资源");
    addStep(panel, "02  生成位流", "完成综合、布局布线<br>和比特流生成");
    JLabel[] step3 = addStep(panel, "03  下载到 FPGA", "将电路下载到实验箱");
    step3TitleLabel = step3[0];
    step3DescLabel = step3[1];
    panel.add(Box.createVerticalGlue());
    return panel;
  }

  private JLabel[] addStep(JPanel panel, String title, String description) {
    JLabel label = new JLabel(title);
    label.setForeground(new Color(203, 213, 225));
    label.setFont(label.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(14f)));
    label.setBorder(BorderFactory.createEmptyBorder(10, 4, 6, 4));
    label.setAlignmentX(LEFT_ALIGNMENT);
    panel.add(label);
    JLabel detail = new JLabel("<html>" + description + "</html>");
    detail.setForeground(new Color(148, 163, 184));
    detail.setFont(detail.getFont().deriveFont(AppPreferences.getScaled(12f)));
    detail.setBorder(BorderFactory.createEmptyBorder(0, 4, 18, 4));
    detail.setAlignmentX(LEFT_ALIGNMENT);
    panel.add(detail);
    return new JLabel[] {label, detail};
  }

  private JPanel buildWorkspace() {
    JPanel panel = new JPanel(new BorderLayout(0, 18));
    panel.setBackground(SURFACE);
    panel.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
    JPanel cards = new JPanel(new GridLayout(1, 4, 12, 0));
    cards.setOpaque(false);
    cards.add(card("端口映射", mappingStatus, "连接电路与板卡资源"));
    cards.add(card("目标开发板", boardCardValue, boardCardNote));
    cards.add(card("综合", yosysStatus, "生成 Xilinx 综合网表"));
    cards.add(card("位流", implementationStatus, "布局布线与位流生成"));
    JPanel topSection = new JPanel();
    topSection.setOpaque(false);
    topSection.setLayout(new BoxLayout(topSection, BoxLayout.Y_AXIS));
    cards.setAlignmentX(LEFT_ALIGNMENT);
    topSection.add(cards);
    initSummaryPanel();
    summaryPanel.setAlignmentX(LEFT_ALIGNMENT);
    topSection.add(Box.createVerticalStrut(12));
    topSection.add(summaryPanel);
    panel.add(topSection, BorderLayout.NORTH);

    output.setEditable(false);
    output.setLineWrap(false);
    output.setBackground(new Color(15, 23, 42));
    output.setForeground(new Color(203, 213, 225));
    output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, AppPreferences.getScaled(12)));
    output.setText("[LoongSim] FPGA 工作流已就绪\n"
        + "[1. 端口映射] 选择工程目录，把电路端口连接到板卡资源。\n"
        + "[2. 生成位流] 自动执行综合、布局布线和位流生成。\n"
        + "[3. 下载到 FPGA] 自动检查下载器和目标芯片，将电路下载到实验箱。\n"
        + "[工具链] " + FpgaToolchain.discover().describe() + "\n");
    output.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
    panel.add(new JScrollPane(output), BorderLayout.CENTER);

    JPanel actions = new JPanel(new BorderLayout());
    actions.setOpaque(false);
    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
    buttons.setOpaque(false);
    JButton help = new JButton("流程说明");
    help.addActionListener(event -> javax.swing.JOptionPane.showMessageDialog(this,
        selectedPlatform().isRemote()
            ? "1. 端口映射：选择工程目录，设置电路端口与远程板卡资源的对应关系。\n"
                + "2. 生成位流：自动完成综合、布局布线并在工程目录下生成 design.bit。\n\n"
                + "生成完成后，请直接到工程目录上传 design.bit 至远程 FPGA 实验平台。\n"
                + "端口映射会自动生成引脚约束（XDC），不需要单独编辑。\n"
                + "修改电路后，需要重新映射端口并生成位流。"
            : "1. 端口映射：选择工程目录，设置电路端口与板卡资源的对应关系。\n"
                + "2. 生成位流：自动完成综合、布局布线和位流生成，无需逐项操作。\n"
                + "3. 下载到 FPGA：自动识别下载器并检查目标芯片，并把生成的电路下载到实验箱。\n\n"
                + "可点击“检测设备”确认实验箱已连接。\n"
                + "端口映射会自动生成引脚约束（XDC），不需要单独编辑。\n"
                + "修改电路后，需要重新映射端口并生成位流。\n"
                + "比特流将被下载到FPGA的临时配置区，实验箱断电后清除。",
        "FPGA 实现流程", javax.swing.JOptionPane.INFORMATION_MESSAGE));
    generateButton.setForeground(Color.WHITE);
    generateButton.setBackground(RED);
    mappingButton.setToolTipText("设置电路端口与板卡资源的对应关系");
    emulateButton.setToolTipText("端口映射完成后，在软件内打开可交互虚拟实验箱验证电路");
    generateButton.setToolTipText("端口配置完成后，自动执行综合、布局布线并生成位流");
    programButton.setToolTipText("位流生成成功后，自动检查设备并下载到 FPGA");
    mappingButton.addActionListener(event -> configurePorts());
    emulateButton.addActionListener(event -> openVirtualBoard());
    generateButton.addActionListener(event -> generateBitstream());
    detectButton.addActionListener(event -> detectDevice());
    programButton.addActionListener(event -> programDevice());
    buttons.add(mappingButton);
    buttons.add(emulateButton);
    buttons.add(generateButton);
    buttons.add(programButton);
    JPanel utilities = new JPanel(new FlowLayout(FlowLayout.LEFT));
    utilities.setOpaque(false);
    utilities.add(help);
    utilities.add(detectButton);
    actions.add(utilities, BorderLayout.WEST);
    actions.add(buttons, BorderLayout.CENTER);
    panel.add(actions, BorderLayout.SOUTH);
    applyTargetPlatform(false);
    setBusy(false);
    return panel;
  }

  private JPanel card(String caption, JLabel value, String note) {
    return card(caption, value, new JLabel(note));
  }

  private JPanel card(String caption, JLabel value, JLabel detail) {
    JPanel panel = new JPanel();
    panel.setBackground(Color.WHITE);
    panel.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createLineBorder(BORDER),
        BorderFactory.createEmptyBorder(14, 16, 14, 16)));
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    JLabel label = new JLabel(caption);
    label.setForeground(MUTED);
    value.setForeground(NAVY);
    value.setFont(value.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(17f)));
    detail.setForeground(MUTED);
    panel.add(label);
    panel.add(Box.createVerticalStrut(7));
    panel.add(value);
    panel.add(Box.createVerticalStrut(5));
    panel.add(detail);
    return panel;
  }

  private void configurePorts() {
    com.cburch.logisim.gui.main.Frame frame =
        owner instanceof com.cburch.logisim.gui.main.Frame
            ? (com.cburch.logisim.gui.main.Frame) owner : null;
    Project project = frame == null ? null : frame.getProject();
    String resolvedBitName = "design.bit";
    if (project != null) {
      java.io.File mainFile = project.getLogisimFile().getLoader().getMainFile();
      if (mainFile == null || project.isFileDirty()) {
        String prompt = mainFile == null
            ? "当前电路尚未保存为 .circ 文件。\n请先保存电路文件，再选择 FPGA 工程目录进行端口映射（生成的位流文件将与该 .circ 文件同名）。"
            : "当前电路有未保存的修改。\n请先保存 .circ 文件，再进行端口映射。";
        int choice = javax.swing.JOptionPane.showConfirmDialog(this, prompt, "保存电路文件",
            javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.INFORMATION_MESSAGE);
        if (choice != javax.swing.JOptionPane.OK_OPTION) {
          appendLog("已取消端口映射，请先保存电路文件。");
          return;
        }
        boolean saved = com.cburch.logisim.proj.ProjectActions.doSave(project);
        mainFile = project.getLogisimFile().getLoader().getMainFile();
        if (!saved || mainFile == null) {
          appendLog("电路未保存，已取消端口映射。");
          return;
        }
      }
      resolvedBitName = FpgaImplementation.bitstreamFileName(mainFile.getName());
    }
    JFileChooser chooser = JFileChoosers.createAt(
        new java.io.File(AppPreferences.FPGA_Workspace.get()));
    chooser.setDialogTitle("选择 FPGA 工程保存目录");
    chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
    chooser.setApproveButtonText("选择此目录");
    if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION
        || chooser.getSelectedFile() == null) {
      appendLog("已取消端口映射，未选择工程目录。");
      return;
    }
    final java.nio.file.Path outputDirectory = chooser.getSelectedFile().toPath();
    final FpgaTargetPlatform platform = selectedPlatform();
    final String bitFileName = resolvedBitName;
    designChanged = false;
    buildingBitstream = false;
    lastProjectDirectory = null;
    lastTopModule = null;
    lastPorts = null;
    lastMappings = null;
    closeVirtualBoard();
    clearBuildSummary();
    lastBitstreamName = bitFileName;
    mappingComplete = false;
    synthesisComplete = false;
    bitstreamComplete = false;
    mappingStatus.setText("导出电路中");
    yosysStatus.setText("等待端口映射");
    implementationStatus.setText("等待端口映射");
    AppPreferences.FPGA_Workspace.set(outputDirectory.toString());
    setBusy(true);
    appendLog("开始生成 Verilog 工程: " + outputDirectory);
    new SwingWorker<LoongSimFpgaFlow.ExportResult, Void>() {
      @Override
      protected LoongSimFpgaFlow.ExportResult doInBackground() throws Exception {
        com.cburch.logisim.gui.main.Frame frame =
            owner instanceof com.cburch.logisim.gui.main.Frame
                ? (com.cburch.logisim.gui.main.Frame) owner : null;
        Project project = frame == null ? null : frame.getProject();
        Circuit circuit = project == null ? null : project.getCurrentCircuit();
        exportThread = Thread.currentThread();
        try {
          return new LoongSimFpgaFlow().generateVerilog(project, circuit, outputDirectory,
              platform, FpgaWorkbench.this::appendLog);
        } finally {
          exportThread = null;
        }
      }

      @Override
      protected void done() {
        LoongSimFpgaFlow.ExportResult completed = null;
        try {
          LoongSimFpgaFlow.ExportResult result = get();
          ensureDesignCurrent();
          lastProjectDirectory = result.getProjectDirectory();
          lastTopModule = result.getTopModule();
          mappingStatus.setText("等待映射");
          appendLog("顶层模块: " + lastTopModule);
          completed = result;
        } catch (Exception exception) {
          buildingBitstream = false;
          mappingStatus.setText("导出失败");
          appendLog("生成失败: " + rootMessage(exception));
        } finally {
          setBusy(false);
        }
        if (completed != null) startPortMapping(completed, platform);
      }
    }.execute();
  }

  private void startPortMapping(LoongSimFpgaFlow.ExportResult result, FpgaTargetPlatform platform) {
    if (result.getPorts().isEmpty()) {
      buildingBitstream = false;
      mappingStatus.setText("缺少端口");
      yosysStatus.setText("缺少顶层端口");
      appendLog("未找到可映射的顶层端口，无法生成 constraints.xdc。");
      return;
    }
    java.util.Map<String, String> mappings = FpgaMappingDialog.show(owner, result.getPorts(), platform);
    if (mappings == null) {
      buildingBitstream = false;
      mappingStatus.setText("未完成映射");
      yosysStatus.setText("等待端口映射");
      appendLog("已取消端口映射。请先完成映射，再生成位流。");
      return;
    }
    setBusy(true);
    mappingStatus.setText("保存映射中");
    appendLog("端口映射已确认，正在生成 constraints.xdc...");
    new SwingWorker<Void, Void>() {
      @Override
      protected Void doInBackground() throws Exception {
        new LoongSimFpgaFlow().completeMapping(result.getProjectDirectory(), result.getTopModule(),
            result.getPorts(), mappings, platform, FpgaWorkbench.this::appendLog);
        return null;
      }

      @Override
      protected void done() {
        try {
          get();
          ensureDesignCurrent();
          lastPorts = result.getPorts();
          lastMappings = new java.util.LinkedHashMap<>(mappings);
          mappingStatus.setText("已映射");
          yosysStatus.setText("等待生成位流");
          implementationStatus.setText("等待生成位流");
          mappingComplete = true;
          appendLog("端口映射完成。可点击“虚拟板卡仿真”先行交互验证，或点击“2. 生成位流”完成综合和布局布线。");
        } catch (Exception exception) {
          buildingBitstream = false;
          mappingStatus.setText("映射失败");
          yosysStatus.setText("映射失败");
          appendLog("XDC 生成失败: " + rootMessage(exception));
        } finally {
          setBusy(false);
        }
      }
    }.execute();
  }

  private void generateBitstream() {
    if (busy || !mappingComplete || lastProjectDirectory == null) return;
    buildingBitstream = true;
    runYosys();
  }

  private void runYosys() {
    if (busy || !mappingComplete || lastProjectDirectory == null || lastTopModule == null) return;
    synthesisComplete = false;
    bitstreamComplete = false;
    implementationStatus.setText("等待综合");
    setBusy(true);
    yosysStatus.setText("综合中");
    appendLog("开始 Yosys 综合...");
    final java.nio.file.Path projectDirectory = lastProjectDirectory;
    final String topModule = lastTopModule;
    new SwingWorker<Void, Void>() {
      @Override
      protected Void doInBackground() throws Exception {
        new LoongSimFpgaFlow().runYosys(projectDirectory, topModule, FpgaWorkbench.this::appendLog);
        return null;
      }

      @Override
      protected void done() {
        try {
          get();
          ensureDesignCurrent();
          yosysStatus.setText("已完成");
          synthesisComplete = true;
        } catch (Exception exception) {
          buildingBitstream = false;
          yosysStatus.setText("失败");
          appendLog("Yosys 失败: " + rootMessage(exception));
        } finally {
          setBusy(false);
        }
        if (buildingBitstream && synthesisComplete) {
          buildingBitstream = false;
          runImplementation();
        }
      }
    }.execute();
  }

  private void setBusy(boolean busy) {
    this.busy = busy;
    targetSelector.setEnabled(!busy);
    mappingButton.setEnabled(!busy);
    emulateButton.setEnabled(!busy && mappingComplete && lastPorts != null && lastMappings != null);
    generateButton.setEnabled(!busy && mappingComplete && lastProjectDirectory != null);
    detectButton.setEnabled(!busy && !selectedPlatform().isRemote() && FpgaToolchain.isWindows());
    programButton.setEnabled(!busy && bitstreamComplete);
  }

  private FpgaTargetPlatform selectedPlatform() {
    FpgaTargetPlatform selected = (FpgaTargetPlatform) targetSelector.getSelectedItem();
    return selected == null ? FpgaTargetPlatform.LOONGSON_BOX : selected;
  }

  private void applyTargetPlatform(boolean logChange) {
    FpgaTargetPlatform platform = selectedPlatform();
    boardCardValue.setText(platform.boardTitle());
    boardCardNote.setText(platform.deviceLabel());
    if (platform.isRemote()) {
      step3TitleLabel.setVisible(false);
      step3DescLabel.setVisible(false);
      detectButton.setVisible(false);
      programButton.setVisible(false);
    } else {
      step3TitleLabel.setVisible(true);
      step3DescLabel.setVisible(true);
      step3TitleLabel.setText("03  下载到 FPGA");
      step3DescLabel.setText("<html>将电路下载到实验箱</html>");
      detectButton.setVisible(true);
      programButton.setVisible(true);
      programButton.setText("3. 下载到 FPGA");
      programButton.setToolTipText("位流生成成功后，自动检查设备并下载到 FPGA");
    }
    if (logChange && lastProjectDirectory != null) {
      mappingComplete = false;
      synthesisComplete = false;
      bitstreamComplete = false;
      lastProjectDirectory = null;
      lastTopModule = null;
      lastPorts = null;
      lastMappings = null;
      closeVirtualBoard();
      clearBuildSummary();
      mappingStatus.setText("未映射");
      yosysStatus.setText("等待端口映射");
      implementationStatus.setText("等待端口映射");
    }
    setBusy(busy);
    if (logChange) {
      appendLog("已切换目标平台: " + platform.displayName()
          + (platform.isRemote() ? "（第 2 步生成 design.bit 后请直接到工程目录上传）" : ""));
    }
  }

  private interface BackgroundAction { void run() throws Exception; }

  private void executeAction(String caption, BackgroundAction action, Runnable success, Runnable failure) {
    if (busy) return;
    setBusy(true);
    appendLog(caption + "...");
    new SwingWorker<Void, Void>() {
      @Override protected Void doInBackground() throws Exception { action.run(); return null; }
      @Override protected void done() {
        try { get(); success.run(); }
        catch (Exception exception) { failure.run(); appendLog(caption + "失败: " + rootMessage(exception)); }
        finally { setBusy(false); }
      }
    }.execute();
  }

  private void runImplementation() {
    if (busy || !synthesisComplete) return;
    bitstreamComplete = false;
    clearBuildSummary();
    implementationStatus.setText("生成中");
    final java.nio.file.Path directory = lastProjectDirectory;
    final String top = lastTopModule;
    final FpgaTargetPlatform platform = selectedPlatform();
    final String bitFileName = lastBitstreamName;
    executeAction("布局布线并生成位流", () -> {
          new FpgaImplementation().buildBitstream(directory, top, platform, bitFileName, this::appendLog);
          ensureDesignCurrent();
        }, () -> {
          bitstreamComplete = true;
          implementationStatus.setText("已生成");
          showBuildSummary(directory.resolve("timing.json"));
          appendLog(platform.isRemote()
              ? "位流生成完成: " + directory.resolve(bitFileName) + "，请直接到工程目录上传至远程 FPGA 实验平台。"
              : "位流生成完成。请点击“3. 下载到 FPGA”；无需再次执行综合或布局布线。");
        }, () -> implementationStatus.setText("失败"));
  }

  private void detectDevice() {
    final java.nio.file.Path directory = lastProjectDirectory;
    String cable = CableSelection.AUTO.argument();
    executeAction("检测设备", () -> new FpgaImplementation().detect(directory == null
        ? java.nio.file.Files.createTempDirectory("loongsim-jtag-") : directory,
        cable, this::appendLog), () -> appendLog("已检测到 FPGA 芯片 XC7A200T。"), () -> {});
  }

  private void programDevice() {
    if (busy || !bitstreamComplete) return;
    final java.nio.file.Path directory = lastProjectDirectory;
    String cable = CableSelection.AUTO.argument();
    executeAction("下载到 FPGA", () -> new FpgaImplementation().program(directory, cable,
        this::appendLog, () -> !designChanged), () -> appendLog("FPGA 已配置，断电后清除。"), () -> {});
  }

  private void ensureDesignCurrent() throws java.io.IOException {
    if (designChanged) throw new java.io.IOException("电路已修改或切换，请重新生成位流");
  }

  private void invalidateDesign() {
    if (lastProjectDirectory == null && !busy) return;
    boolean first = !designChanged;
    designChanged = true;
    Runnable updateUi = () -> {
      buildingBitstream = false;
      mappingComplete = false;
      synthesisComplete = false;
      bitstreamComplete = false;
      lastPorts = null;
      lastMappings = null;
      closeVirtualBoard();
      clearBuildSummary();
      mappingStatus.setText("需重新映射");
      yosysStatus.setText("等待端口映射");
      implementationStatus.setText("电路已修改");
      setBusy(busy);
      if (first) appendLog("电路已修改或切换，旧位流已停用，请重新生成。");
    };
    if (SwingUtilities.isEventDispatchThread()) updateUi.run();
    else SwingUtilities.invokeLater(updateUi);
  }

  private void initSummaryPanel() {
    summaryPanel.setBackground(Color.WHITE);
    summaryPanel.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createLineBorder(BORDER),
        BorderFactory.createEmptyBorder(12, 16, 12, 16)));
    summaryPanel.setLayout(new BoxLayout(summaryPanel, BoxLayout.Y_AXIS));

    JPanel timingRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    timingRow.setOpaque(false);
    timingRow.setAlignmentX(LEFT_ALIGNMENT);
    JLabel sectionTitle = new JLabel("综合与时序摘要");
    sectionTitle.setForeground(MUTED);
    sectionTitle.setFont(sectionTitle.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(12f)));
    summaryBadge.setOpaque(true);
    summaryBadge.setFont(summaryBadge.getFont().deriveFont(Font.BOLD, AppPreferences.getScaled(12f)));
    summaryBadge.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
    summaryTimingLabel.setForeground(NAVY);
    summaryTimingLabel.setFont(summaryTimingLabel.getFont().deriveFont(AppPreferences.getScaled(12f)));
    detailsButton.setFocusable(false);
    detailsButton.setToolTipText("查看各子电路资源统计与关键路径逐跳延迟详情");
    detailsButton.addActionListener(e -> openBuildDetails());
    timingRow.add(sectionTitle);
    timingRow.add(summaryBadge);
    timingRow.add(summaryTimingLabel);
    timingRow.add(detailsButton);

    summaryResourceLabel.setForeground(MUTED);
    summaryResourceLabel.setFont(summaryResourceLabel.getFont().deriveFont(AppPreferences.getScaled(12f)));
    summaryResourceLabel.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
    summaryResourceLabel.setAlignmentX(LEFT_ALIGNMENT);

    summaryPanel.add(timingRow);
    summaryPanel.add(summaryResourceLabel);
    summaryPanel.setVisible(false);
  }

  private void clearBuildSummary() {
    lastBuildSummary = null;
    summaryPanel.setVisible(false);
  }

  private void showBuildSummary(java.nio.file.Path timingJson) {
    if (timingJson == null || !java.nio.file.Files.isRegularFile(timingJson)) return;
    try {
      java.nio.file.Path statsJson = timingJson.resolveSibling("yosys-stats.json");
      FpgaBuildSummary summary = FpgaBuildSummary.parse(timingJson, statsJson);
      lastBuildSummary = summary;
      if (summary.isCombinationalOnly()) {
        summaryBadge.setText("纯组合逻辑");
        summaryBadge.setBackground(new Color(226, 232, 240));
        summaryBadge.setForeground(NAVY);
      } else if (summary.allClocksPassed()) {
        summaryBadge.setText("时序通过");
        summaryBadge.setBackground(new Color(220, 252, 231));
        summaryBadge.setForeground(new Color(22, 101, 52));
      } else {
        summaryBadge.setText("时序不满足");
        summaryBadge.setBackground(new Color(254, 226, 226));
        summaryBadge.setForeground(new Color(153, 27, 27));
      }
      summaryTimingLabel.setText(summary.formatTimingHeadline());
      summaryResourceLabel.setText(summary.formatResourceSummary());
      summaryPanel.setVisible(true);
      for (String line : summary.toLogLines()) {
        appendLog(line);
      }
    } catch (Exception ex) {
      appendLog("解析时序摘要失败: " + rootMessage(ex));
    }
  }

  private void openBuildDetails() {
    if (lastBuildSummary == null) return;
    new FpgaBuildDetailsDialog(this, lastBuildSummary).setVisible(true);
  }

  private void openVirtualBoard() {
    if (busy || !mappingComplete || lastPorts == null || lastMappings == null || sourceProject == null) {
      return;
    }
    Circuit circuit = sourceProject.getCurrentCircuit();
    if (circuit == null) return;
    try {
      closeVirtualBoard();
      VirtualBoardModel model = new VirtualBoardModel(
          circuit, sourceProject.getCircuitState(), sourceProject.getSimulator(),
          lastPorts, lastMappings, selectedPlatform());
      virtualBoardFrame = new VirtualBoardFrame(this, sourceProject, model);
      virtualBoardFrame.setVisible(true);
      virtualBoardFrame.toFront();
    } catch (Exception ex) {
      appendLog("打开虚拟实验箱失败: " + rootMessage(ex));
    }
  }

  private void closeVirtualBoard() {
    if (virtualBoardFrame != null) {
      virtualBoardFrame.dispose();
      virtualBoardFrame = null;
    }
  }

  @Override public void dispose() {
    if (listening && sourceProject != null) {
      sourceProject.removeProjectListener(designListener);
      listening = false;
    }
    invalidateDesign();
    super.dispose();
  }

  private void appendLog(String message) {
    SwingUtilities.invokeLater(() -> {
      output.append(message + "\n");
      output.setCaretPosition(output.getDocument().getLength());
    });
  }

  private static String rootMessage(Exception exception) {
    Throwable current = exception;
    while (current.getCause() != null) current = current.getCause();
    return current.getMessage() == null ? current.toString() : current.getMessage();
  }
}
