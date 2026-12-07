package com.cburch.logisim.gui.chronogram.chronodata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.gui.chronogram.chronogui.ChronoFrame;
import com.cburch.logisim.gui.log.LogFrame;
import com.cburch.logisim.gui.log.LogPanel;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.util.LocaleManager;
import java.awt.GraphicsEnvironment;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.junit.Assume;
import org.junit.Test;

public class ChronoModelEventHandlerTest {
  @Test
  public void autoSelectsChineseClockAndCombinationalSignalsWithoutNoSysclkError() throws Exception {
    Assume.assumeFalse("Headless environment cannot open ChronoFrame JFrame",
        GraphicsEnvironment.isHeadless());
    LocaleManager.setLocale(Locale.SIMPLIFIED_CHINESE);

    // 1. Circuit with Chinese-labeled Clock (not named "sysclk")
    String seqXml = String.join("\n",
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
        "<project source=\"3.3.6\" version=\"1.0\">",
        "  <lib desc=\"#Wiring\" name=\"0\"/>",
        "  <main name=\"main\"/>",
        "  <circuit name=\"main\">",
        "    <comp lib=\"0\" loc=\"(100,100)\" name=\"Clock\">",
        "      <a name=\"label\" val=\"主时钟\"/>",
        "    </comp>",
        "    <comp lib=\"0\" loc=\"(200,100)\" name=\"Pin\">",
        "      <a name=\"facing\" val=\"west\"/>",
        "      <a name=\"output\" val=\"true\"/>",
        "      <a name=\"label\" val=\"输出\"/>",
        "    </comp>",
        "    <wire from=\"(100,100)\" to=\"(200,100)\"/>",
        "  </circuit>",
        "</project>");
    LogisimFile seqFile = new Loader(null).openLogisimFile(
        new ByteArrayInputStream(seqXml.getBytes(StandardCharsets.UTF_8)));
    Project seqProj = new Project(seqFile);
    seqFile.getCircuits().forEach(c -> c.SetProject(seqProj));
    try {
      LogFrame lf = seqProj.getLogFrame();
      assertTrue(lf.ensureDefaultSignalsSelected());
      assertEquals(2, lf.getModel().getSelection().size());
      seqProj.getSimulator().setIsRunning(false);
      ChronoFrame cf = seqProj.getChronoFrame(true);
      assertTrue(cf.getChronoData().size() > 0);
      int initialWidth = cf.getRightPanel().getSignalWidth();
      // Drive two clock half-ticks synchronously and notify LogFrame model
      seqProj.getCircuitState().getPropagator().tick();
      seqProj.getCircuitState().getPropagator().propagate();
      lf.getModel().propagationCompleted();
      seqProj.getCircuitState().getPropagator().tick();
      seqProj.getCircuitState().getPropagator().propagate();
      lf.getModel().propagationCompleted();
      assertTrue("Expected waveform width to grow after clock edges",
          cf.getRightPanel().getSignalWidth() > initialWidth);
      LogPanel reopenedTable = lf.createTablePanel();
      assertTrue("Expected reopened TablePanel to include existing rows",
          reopenedTable.getPreferredSize().height > 60);
      reopenedTable.modelChanged(lf.getModel(), null);
      cf.dispose();
      lf.dispose();
    } finally {
      seqProj.getSimulator().shutDown();
    }

    // 2. Pure combinational circuit with no Clock component
    String combXml = String.join("\n",
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
        "<project source=\"3.3.6\" version=\"1.0\">",
        "  <lib desc=\"#Wiring\" name=\"0\"/>",
        "  <main name=\"main\"/>",
        "  <circuit name=\"main\">",
        "    <comp lib=\"0\" loc=\"(100,100)\" name=\"Pin\">",
        "      <a name=\"label\" val=\"输入A\"/>",
        "    </comp>",
        "    <comp lib=\"0\" loc=\"(200,100)\" name=\"Pin\">",
        "      <a name=\"facing\" val=\"west\"/>",
        "      <a name=\"output\" val=\"true\"/>",
        "      <a name=\"label\" val=\"输出Y\"/>",
        "    </comp>",
        "    <wire from=\"(100,100)\" to=\"(200,100)\"/>",
        "  </circuit>",
        "</project>");
    LogisimFile combFile = new Loader(null).openLogisimFile(
        new ByteArrayInputStream(combXml.getBytes(StandardCharsets.UTF_8)));
    Project combProj = new Project(combFile);
    combFile.getCircuits().forEach(c -> c.SetProject(combProj));
    try {
      LogFrame lf = combProj.getLogFrame();
      assertTrue(lf.ensureDefaultSignalsSelected());
      ChronoFrame cf = combProj.getChronoFrame(true);
      assertEquals(2, cf.getChronoData().size());
      cf.dispose();
      lf.dispose();
    } finally {
      combProj.getSimulator().shutDown();
    }
  }
}
