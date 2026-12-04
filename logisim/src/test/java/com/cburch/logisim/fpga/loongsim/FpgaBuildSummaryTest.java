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
}
