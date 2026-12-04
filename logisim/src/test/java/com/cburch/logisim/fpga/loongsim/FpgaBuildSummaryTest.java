package com.cburch.logisim.fpga.loongsim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FpgaBuildSummaryTest {
  @Test
  public void parsesClockedPassTimingJson() {
    String json = "{"
        + "\"critical_paths\": [{\"path\": ["
        + "{\"delay\": 0.35, \"type\": \"clk-to-q\"},"
        + "{\"delay\": 0.45, \"type\": \"routing\"},"
        + "{\"delay\": 0.125, \"type\": \"logic\"},"
        + "{\"delay\": 0.70, \"type\": \"routing\"},"
        + "{\"delay\": 0.10, \"type\": \"setup\"}"
        + "]}],"
        + "\"fmax\": {\"circuit_instance.FPGA_GlobalClock\": {\"achieved\": 366.9725, \"constraint\": 100}},"
        + "\"utilization\": {"
        + "\"CARRY4\": {\"available\": 33650, \"used\": 2},"
        + "\"DSP48E1\": {\"available\": 740, \"used\": 0},"
        + "\"PAD\": {\"available\": 1062, \"used\": 7},"
        + "\"RAMB18E1\": {\"available\": 730, \"used\": 0},"
        + "\"RAMB36E1\": {\"available\": 365, \"used\": 1},"
        + "\"SLICE_FFX\": {\"available\": 269200, \"used\": 10},"
        + "\"SLICE_LUTX\": {\"available\": 269200, \"used\": 27}"
        + "}}";

    FpgaBuildSummary summary = FpgaBuildSummary.parseJson(json);
    assertFalse(summary.isCombinationalOnly());
    assertTrue(summary.allClocksPassed());
    assertEquals(27, summary.getLutUsed());
    assertEquals(10, summary.getFfUsed());
    assertEquals(2, summary.getCarryUsed());
    assertEquals(1, summary.getBramUsed());
    assertEquals(7, summary.getIoUsed());
    assertEquals(366.9725, summary.getWorstClock().getAchievedMHz(), 0.001);
    assertEquals(1.725, summary.getTotalDelayNs(), 0.001);
    assertEquals(1.15, summary.getRoutingDelayNs(), 0.001);
    assertTrue(summary.formatTimingHeadline().contains("366.97 MHz"));
    assertTrue(summary.formatResourceSummary().contains("LUT: 27 / 269,200"));
  }

  @Test
  public void parsesClockedFailAndCombinationalOnly() {
    String failJson = "{\"fmax\": {\"clk\": {\"achieved\": 42.5, \"constraint\": 100}}, \"utilization\": {}}";
    FpgaBuildSummary fail = FpgaBuildSummary.parseJson(failJson);
    assertFalse(fail.isCombinationalOnly());
    assertFalse(fail.allClocksPassed());
    assertTrue(fail.formatTimingHeadline().contains("42.50 MHz"));

    String combJson = "{\"critical_paths\": [], \"fmax\": {}, \"utilization\": {"
        + "\"SLICE_LUTX\": {\"available\": 269200, \"used\": 4},"
        + "\"IOB33_INBUF_EN\": {\"available\": 500, \"used\": 2},"
        + "\"IOB33_OUTBUF\": {\"available\": 500, \"used\": 1}"
        + "}}";
    FpgaBuildSummary comb = FpgaBuildSummary.parseJson(combJson);
    assertTrue(comb.isCombinationalOnly());
    assertTrue(comb.allClocksPassed());
    assertEquals(3, comb.getIoUsed());
    assertTrue(comb.formatTimingHeadline().contains("纯组合逻辑"));
  }

  @Test
  public void parsesNestedCriticalPathStepsAndPerSubcircuitModuleStats() {
    String timingJson = "{"
        + "\"critical_paths\": [{"
        + "\"from\": \"posedge clk\","
        + "\"to\": \"posedge clk\","
        + "\"path\": ["
        + "{\"delay\": 0.35, \"from\": {\"cell\": \"ff0\", \"loc\": [250, 80], \"port\": \"Q\"}, \"to\": {\"cell\": \"ff0\", \"loc\": [250, 80], \"port\": \"Q\"}, \"type\": \"clk-to-q\"},"
        + "{\"delay\": 0.45, \"from\": {\"cell\": \"ff0\", \"loc\": [250, 80], \"port\": \"Q\"}, \"net\": \"alu_out[0]\", \"sources\": [\"verilog/alu.v:12\"], \"to\": {\"cell\": \"lut0\", \"loc\": [251, 80], \"port\": \"A1\"}, \"type\": \"routing\"},"
        + "{\"delay\": 0.125, \"from\": {\"cell\": \"lut0\", \"loc\": [251, 80], \"port\": \"A1\"}, \"to\": {\"cell\": \"lut0\", \"loc\": [251, 80], \"port\": \"O6\"}, \"type\": \"logic\"}"
        + "]"
        + "}],"
        + "\"fmax\": {\"clk\": {\"achieved\": 200.0, \"constraint\": 100}},"
        + "\"utilization\": {}"
        + "}";
    String statsJson = "{"
        + "\"modules\": {"
        + "\"\\\\main_LoongSimTop_LoongSimBoardTop\": {\"num_wires\": 10, \"num_wire_bits\": 12, \"num_memories\": 0, \"num_memory_bits\": 0, \"num_cells\": 4, \"num_submodules\": 1, \"num_cells_by_type\": {\"$not\": 2, \"main_LoongSimTop\": 1}},"
        + "\"\\\\alu\": {\"num_wires\": 24, \"num_wire_bits\": 64, \"num_memories\": 0, \"num_memory_bits\": 0, \"num_cells\": 18, \"num_submodules\": 0, \"num_cells_by_type\": {\"$add\": 2, \"$mux\": 10, \"$dff\": 6}},"
        + "\"\\\\main\": {\"num_wires\": 12, \"num_wire_bits\": 32, \"num_memories\": 1, \"num_memory_bits\": 256, \"num_cells\": 8, \"num_submodules\": 1, \"num_cells_by_type\": {\"alu\": 1, \"$dff\": 2}}"
        + "}"
        + "}";

    FpgaBuildSummary summary = FpgaBuildSummary.parseJson(timingJson, statsJson);
    assertEquals("posedge clk", summary.getCriticalPathFrom());
    assertEquals("posedge clk", summary.getCriticalPathTo());
    assertEquals(3, summary.getCriticalPathSteps().size());
    assertEquals("时钟到输出", summary.getCriticalPathSteps().get(0).getTypeLabel());
    assertEquals("alu_out[0]", summary.getCriticalPathSteps().get(1).getDisplayTarget());
    assertEquals("(251, 80)", summary.getCriticalPathSteps().get(1).getLocation());
    assertEquals(0.925, summary.getCriticalPathSteps().get(2).getCumulativeNs(), 0.001);

    assertEquals(3, summary.getModuleStats().size());
    assertEquals("alu", summary.getModuleStats().get(0).getModuleName());
    assertFalse(summary.getModuleStats().get(0).isBoardWrapper());
    assertEquals(6, summary.getModuleStats().get(0).getFlipFlops());
    assertTrue(summary.getModuleStats().get(0).formatTopCellTypes().contains("$mux×10"));
    assertEquals("main_LoongSimTop_LoongSimBoardTop", summary.getModuleStats().get(2).getModuleName());
    assertTrue(summary.getModuleStats().get(2).isBoardWrapper());
  }
}
