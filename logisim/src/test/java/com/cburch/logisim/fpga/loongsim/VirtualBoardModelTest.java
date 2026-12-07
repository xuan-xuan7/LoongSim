package com.cburch.logisim.fpga.loongsim;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.fpga.designrulecheck.BubbleInformationContainer;
import com.cburch.logisim.fpga.designrulecheck.Netlist;
import com.cburch.logisim.fpga.designrulecheck.NetlistComponent;
import com.cburch.logisim.fpga.gui.FPGAReport;
import com.cburch.logisim.fpga.hdlgenerator.HDLGeneratorFactory;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.util.LocaleManager;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.Test;

public class VirtualBoardModelTest {
  @Test
  public void drivesSplitInputAndReadsLedAndHexDisplayOnBothPlatforms() throws Exception {
    LocaleManager.setLocale(Locale.SIMPLIFIED_CHINESE);
    String xml = String.join("\n",
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
        "<project source=\"3.3.6\" version=\"1.0\">",
        "  <lib desc=\"#Wiring\" name=\"0\"/>",
        "  <main name=\"main\"/>",
        "  <circuit name=\"main\">",
        "    <comp lib=\"0\" loc=\"(100,100)\" name=\"Pin\">",
        "      <a name=\"width\" val=\"4\"/>",
        "      <a name=\"label\" val=\"data_in\"/>",
        "    </comp>",
        "    <comp lib=\"0\" loc=\"(220,100)\" name=\"Pin\">",
        "      <a name=\"facing\" val=\"west\"/>",
        "      <a name=\"output\" val=\"true\"/>",
        "      <a name=\"width\" val=\"4\"/>",
        "      <a name=\"label\" val=\"hex_out\"/>",
        "    </comp>",
        "    <comp lib=\"0\" loc=\"(100,180)\" name=\"Pin\">",
        "      <a name=\"label\" val=\"btn_in\"/>",
        "    </comp>",
        "    <comp lib=\"0\" loc=\"(220,180)\" name=\"Pin\">",
        "      <a name=\"facing\" val=\"west\"/>",
        "      <a name=\"output\" val=\"true\"/>",
        "      <a name=\"label\" val=\"led_out\"/>",
        "    </comp>",
        "    <wire from=\"(100,100)\" to=\"(220,100)\"/>",
        "    <wire from=\"(100,180)\" to=\"(220,180)\"/>",
        "  </circuit>",
        "</project>");
    LogisimFile file = new Loader(null).openLogisimFile(
        new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    Project project = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(project));
    try {
      project.getSimulator().setIsRunning(false);
      Circuit circuit = file.getMainCircuit();
      List<FpgaPort> ports = List.of(
          new FpgaPort("data_in", FpgaResource.Direction.INPUT, 4, "data_in", Map.of()),
          new FpgaPort("hex_out", FpgaResource.Direction.OUTPUT, 4, "hex_out", Map.of()),
          new FpgaPort("btn_in", FpgaResource.Direction.INPUT, 1, "btn_in", Map.of()),
          new FpgaPort("led_out", FpgaResource.Direction.OUTPUT, 1, "led_out", Map.of()));

      // A7 platform test with split 4-bit input + hex display + momentary button -> LED
      Map<String, String> a7Map = Map.of(
          "data_in[0]", "switch[0]",
          "data_in[1]", "switch[1]",
          "data_in[2]", "switch[2]",
          "data_in[3]", "switch[3]",
          "hex_out", "digit[0].hex",
          "btn_in", "resetn",
          "led_out", "led[0]");
      VirtualBoardModel a7 = new VirtualBoardModel(
          circuit, project.getCircuitState(), project.getSimulator(),
          ports, a7Map, FpgaTargetPlatform.LOONGSON_BOX);

      assertTrue(a7.isMapped("switch[0]"));
      assertTrue(a7.isMomentaryInput("resetn"));
      assertFalse(a7.isMomentaryInput("switch[0]"));
      assertTrue(a7.hasDisplay(0));

      // Set nibble = 0b0001 (1) -> segments b and c lit (indices 1 and 2)
      a7.setInput("switch[0]", true);
      project.getCircuitState().getPropagator().propagate();
      assertArrayEquals(new boolean[] {false, true, true, false, false, false, false},
          a7.getDisplaySegments(0));

      // Toggle switch[0] back to 0 -> nibble 0 -> a,b,c,d,e,f lit, g off
      a7.toggleInput("switch[0]");
      project.getCircuitState().getPropagator().propagate();
      assertArrayEquals(new boolean[] {true, true, true, true, true, true, false},
          a7.getDisplaySegments(0));

      // Active-high internal semantics for A7 resetn -> led[0]
      a7.setInput("resetn", true);
      project.getCircuitState().getPropagator().propagate();
      assertTrue(a7.isLedLit("led[0]"));
      a7.setInput("resetn", false);
      project.getCircuitState().getPropagator().propagate();
      assertFalse(a7.isLedLit("led[0]"));

      // Remote platform test
      Map<String, String> remoteMap = Map.of(
          "data_in[0]", "dip_sw[0]",
          "data_in[1]", "dip_sw[1]",
          "data_in[2]", "dip_sw[2]",
          "data_in[3]", "dip_sw[3]",
          "hex_out", "digit[1].hex",
          "btn_in", "touch_btn[0]",
          "led_out", "leds[0]");
      VirtualBoardModel remote = new VirtualBoardModel(
          circuit, project.getCircuitState(), project.getSimulator(),
          ports, remoteMap, FpgaTargetPlatform.REMOTE_PLATFORM);
      remote.setInput("touch_btn[0]", true);
      project.getCircuitState().getPropagator().propagate();
      assertTrue(remote.isLedLit("leds[0]"));
    } finally {
      project.getSimulator().shutDown();
    }
  }

  @Test
  public void subcircuitLedAndButtonWorkThroughVirtualBoardModel() throws Exception {
    LocaleManager.setLocale(Locale.SIMPLIFIED_CHINESE);
    String xml = String.join("\n",
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
        "<project source=\"3.3.6\" version=\"1.0\">",
        "  <lib desc=\"#Wiring\" name=\"0\"/>",
        "  <lib desc=\"#I/O\" name=\"5\"/>",
        "  <main name=\"main\"/>",
        "  <circuit name=\"sub_io\">",
        "    <comp lib=\"5\" loc=\"(100,100)\" name=\"Button\">",
        "      <a name=\"label\" val=\"sub_btn\"/>",
        "    </comp>",
        "    <comp lib=\"5\" loc=\"(200,100)\" name=\"LED\">",
        "      <a name=\"label\" val=\"sub_led\"/>",
        "    </comp>",
        "    <wire from=\"(100,100)\" to=\"(200,100)\"/>",
        "  </circuit>",
        "  <circuit name=\"main\">",
        "    <comp loc=\"(160,120)\" name=\"sub_io\">",
        "      <a name=\"label\" val=\"u_sub\"/>",
        "    </comp>",
        "  </circuit>",
        "</project>");
    LogisimFile file = new Loader(null).openLogisimFile(
        new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    Project project = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(project));
    try {
      project.getSimulator().setIsRunning(false);
      Circuit main = file.getMainCircuit();
      project.getCircuitState().getPropagator().propagate();
      Netlist netlist = main.getNetList();
      netlist.clear();
      netlist.DesignRuleCheckResult(new FPGAReport(message -> {}), "VERILOG", true, new ArrayList<>());

      String btnPort = null;
      String ledPort = null;
      for (Map.Entry<ArrayList<String>, NetlistComponent> entry :
          netlist.GetMappableResources(new ArrayList<>(), false).entrySet()) {
        BubbleInformationContainer ids = entry.getValue().GetGlobalBubbleId(entry.getKey());
        if (ids == null) continue;
        if (ids.GetInputStartIndex() >= 0) {
          btnPort = HDLGeneratorFactory.LocalInputBubbleBusname + "[" + ids.GetInputStartIndex() + "]";
        }
        if (ids.GetOutputStartIndex() >= 0) {
          ledPort = HDLGeneratorFactory.LocalOutputBubbleBusname + "[" + ids.GetOutputStartIndex() + "]";
        }
      }
      assertTrue("Expected subcircuit button port", btnPort != null);
      assertTrue("Expected subcircuit led port", ledPort != null);
      List<FpgaPort> ports = List.of(
          new FpgaPort(btnPort, FpgaResource.Direction.INPUT, 1, "sub_btn", Map.of()),
          new FpgaPort(ledPort, FpgaResource.Direction.OUTPUT, 1, "sub_led", Map.of()));
      Map<String, String> mappings = Map.of(btnPort, "resetn", ledPort, "led[0]");
      VirtualBoardModel model = new VirtualBoardModel(
          main, project.getCircuitState(), project.getSimulator(),
          ports, mappings, FpgaTargetPlatform.LOONGSON_BOX);
      assertFalse(model.isLedLit("led[0]"));
      model.setInput("resetn", true);
      project.getCircuitState().getPropagator().propagate();
      assertTrue(model.isLedLit("led[0]"));
      model.setInput("resetn", false);
      project.getCircuitState().getPropagator().propagate();
      assertFalse(model.isLedLit("led[0]"));
    } finally {
      project.getSimulator().shutDown();
    }
  }

  @Test
  public void netlistHandlesDifferentFanoutOverlappingSplittersWithoutCrashing() throws Exception {
    String xml = String.join("\n",
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
        "<project source=\"3.3.6\" version=\"1.0\">",
        "  <lib desc=\"#Wiring\" name=\"0\"/>",
        "  <main name=\"main\"/>",
        "  <circuit name=\"main\">",
        "    <comp lib=\"0\" loc=\"(100,100)\" name=\"Splitter\">",
        "      <a name=\"fanout\" val=\"2\"/>",
        "      <a name=\"incoming\" val=\"2\"/>",
        "    </comp>",
        "    <comp lib=\"0\" loc=\"(100,100)\" name=\"Splitter\">",
        "      <a name=\"fanout\" val=\"4\"/>",
        "      <a name=\"incoming\" val=\"4\"/>",
        "    </comp>",
        "  </circuit>",
        "</project>");
    LogisimFile file = new Loader(null).openLogisimFile(
        new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    Project project = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(project));
    try {
      Netlist netlist = file.getMainCircuit().getNetList();
      netlist.clear();
      netlist.DesignRuleCheckResult(new FPGAReport(message -> {}), "VERILOG", true, new ArrayList<>());
    } finally {
      project.getSimulator().shutDown();
    }
  }
}
