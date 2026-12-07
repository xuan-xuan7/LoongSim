/**
 * This file is part of logisim-evolution.
 *
 * Logisim-evolution is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Logisim-evolution is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * for more details.
 *
 * You should have received a copy of the GNU General Public License along 
 * with logisim-evolution. If not, see <http://www.gnu.org/licenses/>.
 *
 * Original code by Carl Burch (http://www.cburch.com), 2011.
 * Subsequent modifications by:
 *   + College of the Holy Cross
 *     http://www.holycross.edu
 *   + Haute École Spécialisée Bernoise/Berner Fachhochschule
 *     http://www.bfh.ch
 *   + Haute École du paysage, d'ingénierie et d'architecture de Genève
 *     http://hepia.hesge.ch/
 *   + Haute École d'Ingénierie et de Gestion du Canton de Vaud
 *     http://www.heig-vd.ch/
 */

package com.cburch.logisim.gui.chronogram.chronogui;

import static com.cburch.logisim.gui.Strings.S;

import com.cburch.logisim.circuit.Simulator;
import com.cburch.logisim.circuit.SimulatorEvent;
import com.cburch.logisim.circuit.SimulatorListener;
import com.cburch.logisim.gui.chronogram.chronodata.ChronoData;
import com.cburch.logisim.gui.chronogram.chronodata.ChronoDataWriter;
import com.cburch.logisim.gui.chronogram.chronodata.ChronoModelEventHandler;
import com.cburch.logisim.gui.chronogram.chronodata.NoSysclkException;
import com.cburch.logisim.gui.chronogram.chronodata.SignalDataBus;
import com.cburch.logisim.gui.chronogram.chronodata.TimelineParam;
import com.cburch.logisim.gui.generic.LFrame;
import com.cburch.logisim.gui.generic.OptionPane;
import com.cburch.logisim.gui.icons.SimulationIcon;
import com.cburch.logisim.gui.log.LogFrame;
import com.cburch.logisim.gui.log.LogPanel;
import com.cburch.logisim.gui.log.ModelEvent;
import com.cburch.logisim.gui.log.ModelListener;
import com.cburch.logisim.proj.Project;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.AdjustmentEvent;
import java.awt.event.AdjustmentListener;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.WindowEvent;
import java.awt.event.WindowListener;
import java.io.File;
import java.util.prefs.Preferences;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;

/** Main chronogram JFrame Creates the chronogram */
public class ChronoFrame extends LFrame implements KeyListener, WindowListener {
  JFileChooser fc;

  /** Listener to the button, the scrollbars, splitPane divider */
  private class MyListener implements ActionListener, AdjustmentListener {

    private ChronoFrame chronoFrame;

    public MyListener(ChronoFrame cf) {
      chronoFrame = cf;
    }

    /** Load or export button event handler */
    @Override
    public void actionPerformed(ActionEvent e) {
      if ("play".equals(e.getActionCommand())) {
        if (simulator != null) {
          simulator.setIsRunning(!simulator.isRunning());
          syncSimButtons();
        }
      } else if ("step".equals(e.getActionCommand())) {
        if (simulator != null) {
          simulator.step();
        }
      } else if ("tplay".equals(e.getActionCommand())) {
        if (simulator != null) {
          if (!simulator.isRunning()) {
            simulator.setIsRunning(true);
          }
          simulator.setIsTicking(!simulator.isTicking());
          syncSimButtons();
        }
      } else if ("thalf".equals(e.getActionCommand())) {
        if (simulator != null) {
          if (!simulator.isRunning()) simulator.setIsRunning(true);
          simulator.tick(1);
        }
      } else if ("tfull".equals(e.getActionCommand())) {
        if (simulator != null) {
          if (!simulator.isRunning()) simulator.setIsRunning(true);
          simulator.tick(2);
        }
      }
    }

    /** rightScroll horizontal movement */
    @Override
    public void adjustmentValueChanged(AdjustmentEvent e) {
      if (rightPanel != null) {
        rightPanel.adjustmentValueChanged(e.getValue());
      }
    }
  }

  private static final long serialVersionUID = 1L;
  private Simulator simulator;
  private Project project;
  private ChronoData chronogramData;
  private JPanel mainPanel;
  private Preferences prefs;
  private LogFrame logFrame;
  // top bar
  private JPanel topBar;
  private JLabel statusLabel;
  // split pane & tabs
  private JTabbedPane tabbedPane;
  private RightPanel rightPanel;
  private LeftPanel leftPanel;
  private CommonPanelParam commonPanelParam;
  private JScrollPane leftScroll;
  private JScrollPane rightScroll;
  private JSplitPane mainSplitPane;
  private TimelineParam timelineParam;
  private boolean selectionDirty;
  private com.cburch.logisim.gui.log.Model boundModel;
  private LogPanel selectionTabPanel;
  private LogPanel tableTabPanel;
  private final ModelListener selectionWatcher = new ModelListener() {
    @Override public void entryAdded(ModelEvent event, com.cburch.logisim.data.Value[] values) {}
    @Override public void filePropertyChanged(ModelEvent event) {}
    @Override public void selectionChanged(ModelEvent event) {
      selectionDirty = true;
      if (tabbedPane != null && tabbedPane.getSelectedComponent() == mainSplitPane) {
        javax.swing.SwingUtilities.invokeLater(() -> {
          if (selectionDirty && tabbedPane != null
              && tabbedPane.getSelectedComponent() == mainSplitPane) {
            rebuildWaveformFromSelection();
          }
        });
      }
    }
  };
  // event managers
  private MyListener myListener = new MyListener(this);
  private DrawAreaEventManager mDrawAreaEventManager;
  private DrawAreaManager mDrawAreaManager;
  // graphical
  private int dividerLocation = 353;
  // mode
  private boolean realTimeMode;
  private ChronoModelEventHandler chronoModelEventHandler;
  private final SimulationIcon simStopIcon = new SimulationIcon(SimulationIcon.SIM_PAUSE);
  private final SimulationIcon simEnableIcon = new SimulationIcon(SimulationIcon.SIM_ENABLE);
  private JButton playButton;
  private JButton tplayButton;
  private final SimulatorListener simListener = new SimulatorListener() {
    @Override public void propagationCompleted(SimulatorEvent e) {}
    @Override public void tickCompleted(SimulatorEvent e) {}
    @Override public void simulatorStateChanged(SimulatorEvent e) {
      SwingUtilities.invokeLater(ChronoFrame.this::syncSimButtons);
    }
  };

  /** Offline mode ChronoFrame constructor */
  public ChronoFrame(Project prj) {
    super(false,prj);
    realTimeMode = false;
    commonPanelParam = new CommonPanelParam(20, 38);
    createMainStructure();
  }

  /** Real time mode ChronoFrame constructor */
  public ChronoFrame(Project prj, LogFrame logFrame) {
    super(false,prj);
    realTimeMode = true;

    this.logFrame = logFrame;
    timelineParam = logFrame.getTimelineParam();
    commonPanelParam = new CommonPanelParam(20, 38);
    project = prj;
    simulator = prj.getSimulator();
    if (simulator != null) {
      simulator.addSimulatorListener(simListener);
    }
    chronogramData = new ChronoData();
    try {
      boundModel = logFrame.getModel();
      chronoModelEventHandler = new ChronoModelEventHandler(this, boundModel, prj);
      if (boundModel != null) {
        boundModel.addModelListener(selectionWatcher);
      }
      createMainStructure();
      fillMainSPlitPane();

      if (chronogramData.size() == 0) {
        statusLabel.setText(S.get("SimStatusNoSignal"));
      } else {
        tabbedPane.setSelectedComponent(mainSplitPane);
        statusLabel.setText(S.get("SimStatusCurrentScheme"));
      }

    } catch (NoSysclkException ex) {
      createMainStructure();
      statusLabel.setText(S.get("SimStatusNoSysclk"));
    }
  }

  /** Creates the main panels for the chronogram */
  private void createMainStructure() {
    mDrawAreaEventManager = new DrawAreaEventManager();
    mDrawAreaManager = new DrawAreaManager(this);
    mDrawAreaEventManager.addDrawAreaListener(mDrawAreaManager);
    mainPanel = new JPanel();
    mainPanel.setLayout(new BorderLayout());
    mainPanel.setFocusable(true);
    mainPanel.requestFocus();
    mainPanel.addKeyListener(this);
    addWindowListener(this);

    // top bar
    topBar = new JPanel();
    topBar.setLayout(new FlowLayout(FlowLayout.LEFT));

    // Toolbar
    JToolBar bar = new JToolBar();
    bar.setFocusable(false);
    playButton = new JButton(simStopIcon);
    playButton.setActionCommand("play");
    playButton.addActionListener(myListener);
    playButton.setToolTipText("开始/暂停仿真");
    playButton.setFocusable(false);
    bar.add(playButton);
    JButton stepButton = new JButton(new SimulationIcon(SimulationIcon.SIM_STEP));
    stepButton.setActionCommand("step");
    stepButton.addActionListener(myListener);
    stepButton.setToolTipText("单步仿真");
    stepButton.setFocusable(false);
    bar.add(stepButton);
    tplayButton = new JButton(simEnableIcon);
    tplayButton.setActionCommand("tplay");
    tplayButton.addActionListener(myListener);
    tplayButton.setToolTipText("开启/停止连续时钟");
    tplayButton.setFocusable(false);
    bar.add(tplayButton);
    syncSimButtons();
    JButton thalfButton = new JButton(new SimulationIcon(SimulationIcon.SIM_HALF_TICK));
    thalfButton.setActionCommand("thalf");
    thalfButton.addActionListener(myListener);
    thalfButton.setToolTipText("半周期时钟");
    thalfButton.setFocusable(false);
    bar.add(thalfButton);
    JButton tfullButton = new JButton(new SimulationIcon(SimulationIcon.SIM_FULL_TICK));
    tfullButton.setActionCommand("tfull");
    tfullButton.addActionListener(myListener);
    tfullButton.setToolTipText("全周期时钟");
    tfullButton.setFocusable(false);
    bar.add(tfullButton);

    mainPanel.add(BorderLayout.NORTH, bar);

    statusLabel = new JLabel();
    topBar.add(new JLabel(S.get("SimStatusName")));
    topBar.add(statusLabel);
    mainPanel.add(BorderLayout.SOUTH, topBar);

    // split pane inside 3-tabbed workspace
    mainSplitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
    tabbedPane = new JTabbedPane();
    if (logFrame != null) {
      selectionTabPanel = logFrame.createSelectionPanel();
      tabbedPane.addTab(selectionTabPanel.getTitle(), selectionTabPanel);
    }
    tabbedPane.addTab("波形显示", mainSplitPane);
    if (logFrame != null) {
      tableTabPanel = logFrame.createTablePanel();
      tabbedPane.addTab(tableTabPanel.getTitle(), tableTabPanel);
    }
    tabbedPane.addChangeListener(e -> {
      if (tabbedPane.getSelectedComponent() == mainSplitPane && selectionDirty) {
        rebuildWaveformFromSelection();
      }
    });
    mainPanel.add(BorderLayout.CENTER, tabbedPane);

    setTitle("时序波形图: " + (project == null ? "" : project.getLogisimFile().getDisplayName()));
    setResizable(true);
    setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    setSize(new Dimension(1024, 768));

    setContentPane(mainPanel);

    prefs = Preferences.userRoot().node(this.getClass().getName());
    setLocation(prefs.getInt("X", 0), prefs.getInt("Y", 0));
    setSize(prefs.getInt("W", getSize().width), prefs.getInt("H", getSize().height));

    setVisible(true);
  }

  /**
   * Popup an error message
   *
   * @param err Error message
   */
  public void errorMessage(String err) {
    OptionPane.showMessageDialog(mainPanel, err, "", OptionPane.ERROR_MESSAGE);
  }

  /** Export the current chronogram to file */
  public void exportFile(String file) {
    ChronoDataWriter.export(file, timelineParam, chronogramData);
  }

  public void exportImage(File file) {
    ImageExporter ie =
        new ImageExporter(this, chronogramData, this.getCommonPanelParam().getHeaderHeight());
    ie.createImage(file);
  }

  /** Fill the splitPane with the two panels (SignalName and SignalDraw) */
  private void fillMainSPlitPane() {
    mainSplitPane.setDividerSize(5);

    // ===Left Side===
    leftPanel = new LeftPanel(this, mDrawAreaEventManager);
    leftScroll = new JScrollPane(leftPanel);

    // ===Right Side===
    // keep scroolbar position
    int scrollBarCursorPos =
        rightScroll == null ? 0 : rightScroll.getHorizontalScrollBar().getValue();
    if (rightPanel == null) {
      rightPanel = new RightPanel(this, mDrawAreaEventManager);
    } else {
      rightPanel = new RightPanel(rightPanel);
    }

    rightScroll = new JScrollPane(rightPanel);
    rightScroll.getHorizontalScrollBar().addAdjustmentListener(myListener);

    // Synchronize the two scrollbars
    leftScroll.getVerticalScrollBar().setModel(rightScroll.getVerticalScrollBar().getModel());

    mainSplitPane.setLeftComponent(leftScroll);
    mainSplitPane.setRightComponent(rightScroll);

    // right scrollbar position
    rightScroll.getHorizontalScrollBar().setValue(scrollBarCursorPos);
    mDrawAreaManager.drawVerticalMouseClicked();
    rightScroll.getHorizontalScrollBar().setValue(scrollBarCursorPos);

    // keep leftpanel signal value up to date
    mDrawAreaManager.refreshSignalsValues();

    mainSplitPane.setDividerLocation(dividerLocation);
  }

  // accessors
  public ChronoData getChronoData() {
    return chronogramData;
  }

  public CommonPanelParam getCommonPanelParam() {
    return commonPanelParam;
  }

  public int getDividerLocation() {
    return dividerLocation;
  }

  public LeftPanel getLeftPanel() {
    return leftPanel;
  }

  public Project getProject() {
    return project;
  }

  public RightPanel getRightPanel() {
    return rightPanel;
  }

  public TimelineParam getTimelineParam() {
    return timelineParam;
  }

  public int getVisibleSignalsWidth() {
    if (mainSplitPane == null || mainSplitPane.getRightComponent() == null) {
      return Math.max(200, getWidth() - dividerLocation);
    }
    int w = mainSplitPane.getRightComponent().getWidth();
    return w > 0 ? w : Math.max(200, getWidth() - dividerLocation);
  }

  public boolean isRealTimeMode() {
    return realTimeMode;
  }

  @Override
  public void keyPressed(KeyEvent ke) {
    int keyCode = ke.getKeyCode();
    if (keyCode == KeyEvent.VK_F2) {
      simulator.tick(2);
    }
  }

  @Override
  public void keyReleased(KeyEvent ke) {
    // throw new UnsupportedOperationException("Not supported yet.");
  }

  @Override
  public void keyTyped(KeyEvent ke) {
    // throw new UnsupportedOperationException("Not supported yet.");
  }

  /** Load the chronogram from the log file */
  public void loadFile(String logFile) {
    try {
      ChronoData tmp = new ChronoData(logFile, this);
      if (tmp != null) {
        realTimeMode = false;
        chronogramData = tmp;
        fillMainSPlitPane();
        statusLabel.setText(S.get("InputFileLoaded") + logFile);
      }
    } catch (NoSysclkException ex) {
      errorMessage(S.get("InputFileNoSysclk"));
    } catch (Exception ex) {
      errorMessage(ex.toString());
    }
  }

  /**
   * Repaint all signals
   *
   * @param force If true, calls SwingUtilities.updateComponentTreeUI(this);
   */
  private void rebuildWaveformFromSelection() {
    selectionDirty = false;
    if (logFrame == null || logFrame.getModel() == null) return;
    if (chronoModelEventHandler != null) {
      logFrame.getModel().removeModelListener(chronoModelEventHandler);
    }
    if (chronoModelEventHandler != null && boundModel != null) {
      boundModel.removeModelListener(chronoModelEventHandler);
      chronoModelEventHandler.dispose();
    }
    chronogramData = new ChronoData();
    try {
      boundModel = logFrame.getModel();
      chronoModelEventHandler = new ChronoModelEventHandler(this, boundModel, project);
      rightPanel = null;
      fillMainSPlitPane();
      if (chronogramData.size() == 0) {
        statusLabel.setText(S.get("SimStatusNoSignal"));
      } else {
        statusLabel.setText(S.get("SimStatusCurrentScheme"));
      }
    } catch (NoSysclkException ex) {
      statusLabel.setText(S.get("SimStatusNoSysclk"));
    }
  }

  private void syncSimButtons() {
    boolean running = simulator != null && simulator.isRunning();
    boolean ticking = simulator != null && simulator.isTicking();
    simStopIcon.setType(running ? SimulationIcon.SIM_PAUSE : SimulationIcon.SIM_PLAY);
    simEnableIcon.setType(ticking ? SimulationIcon.SIM_DISABLE : SimulationIcon.SIM_ENABLE);
    if (playButton != null) playButton.repaint();
    if (tplayButton != null) tplayButton.repaint();
  }

  public void repaintAll(boolean force) {
    if (rightPanel == null) return;
    rightPanel.repaintAll();
    if (mDrawAreaManager != null) {
      mDrawAreaManager.refreshSignalsValues();
    }
    if (this.isRealTimeMode()) {
      Runnable refreshScroll = () -> {
        if (rightScroll == null || rightPanel == null) return;
        rightPanel.revalidate();
        rightScroll.revalidate();
        int viewportW = rightScroll.getViewport() == null ? 0 : rightScroll.getViewport().getWidth();
        int targetScroll = Math.max(0, rightPanel.getSignalWidth() - viewportW);
        rightScroll.getHorizontalScrollBar().setValue(targetScroll);
        rightPanel.repaint();
      };
      if (SwingUtilities.isEventDispatchThread()) refreshScroll.run();
      else SwingUtilities.invokeLater(refreshScroll);
    }
    if (force) {
      SwingUtilities.updateComponentTreeUI(this);
    }
  }

  public void setScrollbarPosition(int pos) {
    rightScroll.getHorizontalScrollBar().setValue(pos);
  }

  public void setTimelineParam(TimelineParam timelineParam) {
    this.timelineParam = timelineParam;
  }

  /**
   * Switch bus between signle bus view or detailed signals view
   *
   * @param choosenBus Bus to expand or contract
   * @param expand true: expand, false:contract
   */
  public void toggleBusExpand(SignalDataBus choosenBus, boolean expand) {
    synchronized (chronogramData) {
      if (expand) {
        chronogramData.expandBus(choosenBus);
      } else {
        chronogramData.contractBus(choosenBus);
      }
    }
    fillMainSPlitPane();
  }

  @Override
  public void windowActivated(WindowEvent we) {}

  @Override
  public void windowClosed(WindowEvent we) {}

  private void detachAllListeners() {
    if (simulator != null) {
      simulator.removeSimulatorListener(simListener);
    }
    if (boundModel != null) {
      boundModel.removeModelListener(selectionWatcher);
      if (chronoModelEventHandler != null) {
        boundModel.removeModelListener(chronoModelEventHandler);
      }
    }
    if (chronoModelEventHandler != null) {
      chronoModelEventHandler.dispose();
    }
    if (selectionTabPanel != null) {
      selectionTabPanel.modelChanged(boundModel, null);
    }
    if (tableTabPanel != null) {
      tableTabPanel.modelChanged(boundModel, null);
    }
  }

  @Override
  public void windowClosing(WindowEvent we) {
    detachAllListeners();
  }

  @Override
  public void dispose() {
    detachAllListeners();
    super.dispose();
  }

  @Override
  public void windowDeactivated(WindowEvent e) {
    prefs.putInt("X", getX());
    prefs.putInt("Y", getY());
    prefs.putInt("W", getWidth());
    prefs.putInt("H", getHeight());
  }

  @Override
  public void windowDeiconified(WindowEvent we) {}

  @Override
  public void windowIconified(WindowEvent we) {}

  @Override
  public void windowOpened(WindowEvent we) {}
}
