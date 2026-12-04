package com.cburch.logisim.fpga.loongsim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java parser for nextpnr-xilinx {@code timing.json} and Yosys {@code yosys-stats.json}.
 */
public final class FpgaBuildSummary {
  public static final class ClockTiming {
    private final String clockName;
    private final double achievedMHz;
    private final double constraintMHz;

    public ClockTiming(String clockName, double achievedMHz, double constraintMHz) {
      this.clockName = clockName;
      this.achievedMHz = achievedMHz;
      this.constraintMHz = constraintMHz;
    }

    public String getClockName() { return clockName; }
    public double getAchievedMHz() { return achievedMHz; }
    public double getConstraintMHz() { return constraintMHz; }
    public boolean isPassed() { return achievedMHz >= constraintMHz; }
    public double getMarginMHz() { return achievedMHz - constraintMHz; }
  }

  public static final class ModuleStat {
    private final String moduleName;
    private final boolean boardWrapper;
    private final int cells;
    private final int submodules;
    private final int wires;
    private final int wireBits;
    private final int memories;
    private final int memoryBits;
    private final int flipFlops;
    private final Map<String, Integer> cellsByType;

    public ModuleStat(String moduleName, boolean boardWrapper, int cells, int submodules,
        int wires, int wireBits, int memories, int memoryBits, int flipFlops,
        Map<String, Integer> cellsByType) {
      this.moduleName = moduleName;
      this.boardWrapper = boardWrapper;
      this.cells = cells;
      this.submodules = submodules;
      this.wires = wires;
      this.wireBits = wireBits;
      this.memories = memories;
      this.memoryBits = memoryBits;
      this.flipFlops = flipFlops;
      this.cellsByType = Collections.unmodifiableMap(new LinkedHashMap<>(cellsByType));
    }

    public String getModuleName() { return moduleName; }
    public boolean isBoardWrapper() { return boardWrapper; }
    public int getCells() { return cells; }
    public int getSubmodules() { return submodules; }
    public int getWires() { return wires; }
    public int getWireBits() { return wireBits; }
    public int getMemories() { return memories; }
    public int getMemoryBits() { return memoryBits; }
    public int getFlipFlops() { return flipFlops; }
    public Map<String, Integer> getCellsByType() { return cellsByType; }

    public String formatTopCellTypes() {
      if (cellsByType.isEmpty()) return "—";
      List<Map.Entry<String, Integer>> entries = new ArrayList<>(cellsByType.entrySet());
      entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
      StringBuilder sb = new StringBuilder();
      int count = Math.min(4, entries.size());
      for (int i = 0; i < count; i++) {
        if (i > 0) sb.append(", ");
        Map.Entry<String, Integer> e = entries.get(i);
        sb.append(e.getKey()).append("×").append(e.getValue());
      }
      if (entries.size() > 4) sb.append(" ...");
      return sb.toString();
    }
  }

  public static final class CriticalPathStep {
    private final int stepIndex;
    private final String type;
    private final double delayNs;
    private final double cumulativeNs;
    private final String netName;
    private final String fromCell;
    private final String fromPort;
    private final String toCell;
    private final String toPort;
    private final String location;
    private final String source;

    public CriticalPathStep(int stepIndex, String type, double delayNs, double cumulativeNs,
        String netName, String fromCell, String fromPort, String toCell, String toPort,
        String location, String source) {
      this.stepIndex = stepIndex;
      this.type = type;
      this.delayNs = delayNs;
      this.cumulativeNs = cumulativeNs;
      this.netName = netName;
      this.fromCell = fromCell;
      this.fromPort = fromPort;
      this.toCell = toCell;
      this.toPort = toPort;
      this.location = location;
      this.source = source;
    }

    public int getStepIndex() { return stepIndex; }
    public String getType() { return type; }
    public double getDelayNs() { return delayNs; }
    public double getCumulativeNs() { return cumulativeNs; }
    public String getNetName() { return netName; }
    public String getFromCell() { return fromCell; }
    public String getFromPort() { return fromPort; }
    public String getToCell() { return toCell; }
    public String getToPort() { return toPort; }
    public String getLocation() { return location; }
    public String getSource() { return source; }

    public String getTypeLabel() {
      switch (type) {
        case "clk-to-q": return "时钟到输出";
        case "routing": return "布线延迟";
        case "logic": return "组合逻辑";
        case "setup": return "建立时间";
        default: return type;
      }
    }

    public String getDisplayTarget() {
      String raw;
      if ("routing".equals(type) && !netName.isEmpty()) {
        raw = netName;
      } else if (!toCell.isEmpty()) {
        raw = toPort.isEmpty() ? toCell : toCell + "." + toPort;
      } else {
        raw = netName;
      }
      if (raw.length() > 80) {
        return "..." + raw.substring(raw.length() - 77);
      }
      return raw.isEmpty() ? "—" : raw;
    }
  }

  private final int lutUsed;
  private final int lutAvailable;
  private final int ffUsed;
  private final int ffAvailable;
  private final int carryUsed;
  private final int bramUsed;
  private final int bramAvailable;
  private final int dspUsed;
  private final int ioUsed;
  private final List<ClockTiming> clocks;
  private final double totalDelayNs;
  private final double logicDelayNs;
  private final double routingDelayNs;
  private final String criticalPathFrom;
  private final String criticalPathTo;
  private final List<CriticalPathStep> criticalPathSteps;
  private final List<ModuleStat> moduleStats;

  private FpgaBuildSummary(int lutUsed, int lutAvailable, int ffUsed, int ffAvailable,
      int carryUsed, int bramUsed, int bramAvailable, int dspUsed, int ioUsed,
      List<ClockTiming> clocks, double totalDelayNs, double logicDelayNs, double routingDelayNs,
      String criticalPathFrom, String criticalPathTo,
      List<CriticalPathStep> criticalPathSteps, List<ModuleStat> moduleStats) {
    this.lutUsed = lutUsed;
    this.lutAvailable = lutAvailable;
    this.ffUsed = ffUsed;
    this.ffAvailable = ffAvailable;
    this.carryUsed = carryUsed;
    this.bramUsed = bramUsed;
    this.bramAvailable = bramAvailable;
    this.dspUsed = dspUsed;
    this.ioUsed = ioUsed;
    this.clocks = Collections.unmodifiableList(new ArrayList<>(clocks));
    this.totalDelayNs = totalDelayNs;
    this.logicDelayNs = logicDelayNs;
    this.routingDelayNs = routingDelayNs;
    this.criticalPathFrom = criticalPathFrom;
    this.criticalPathTo = criticalPathTo;
    this.criticalPathSteps = Collections.unmodifiableList(new ArrayList<>(criticalPathSteps));
    this.moduleStats = Collections.unmodifiableList(new ArrayList<>(moduleStats));
  }

  public static FpgaBuildSummary parse(Path timingJsonPath) throws IOException {
    return parse(timingJsonPath, null);
  }

  public static FpgaBuildSummary parse(Path timingJsonPath, Path yosysStatsJsonPath)
      throws IOException {
    String timingJson = Files.readString(timingJsonPath, StandardCharsets.UTF_8);
    String statsJson = null;
    if (yosysStatsJsonPath != null && Files.isRegularFile(yosysStatsJsonPath)) {
      statsJson = Files.readString(yosysStatsJsonPath, StandardCharsets.UTF_8);
    }
    return parseJson(timingJson, statsJson);
  }

  public static FpgaBuildSummary parseJson(String timingJson) {
    return parseJson(timingJson, null);
  }

  public static FpgaBuildSummary parseJson(String json, String yosysStatsJson) {
    if (json == null) json = "";
    String utilBlock = extractObject(json, "\"utilization\"");
    int[] lut = parseResource(utilBlock, "SLICE_LUTX");
    int[] ff = parseResource(utilBlock, "SLICE_FFX");
    int[] carry = parseResource(utilBlock, "CARRY4");
    int[] ramb18 = parseResource(utilBlock, "RAMB18E1");
    int[] ramb36 = parseResource(utilBlock, "RAMB36E1");
    int[] dsp = parseResource(utilBlock, "DSP48E1");
    int[] pad = parseResource(utilBlock, "PAD");
    int ioUsed = pad[0];
    if (ioUsed == 0) {
      ioUsed = parseResource(utilBlock, "IOB33_INBUF_EN")[0]
          + parseResource(utilBlock, "IOB33_OUTBUF")[0];
    }
    int bramUsed = ramb18[0] + ramb36[0];
    int bramAvail = ramb36[1] > 0 ? ramb36[1] : ramb18[1];

    String fmaxBlock = extractObject(json, "\"fmax\"");
    List<ClockTiming> clocks = parseClocks(fmaxBlock);

    double totalDelay = 0.0;
    double logicDelay = 0.0;
    double routingDelay = 0.0;
    String pathFrom = "";
    String pathTo = "";
    List<CriticalPathStep> steps = new ArrayList<>();
    String pathBlock = extractFirstArrayObject(json, "\"critical_paths\"");
    if (!pathBlock.isEmpty()) {
      pathFrom = extractString(pathBlock, "from");
      pathTo = extractString(pathBlock, "to");
      String stepsArray = extractArray(pathBlock, "\"path\"");
      List<String> stepObjects = splitArrayObjects(stepsArray);
      int idx = 1;
      for (String obj : stepObjects) {
        double delay = extractDouble(obj, "delay");
        String type = extractString(obj, "type");
        if (type.isEmpty()) continue;
        totalDelay += delay;
        if ("routing".equals(type)) routingDelay += delay;
        else logicDelay += delay;

        String netName = extractString(obj, "net");
        String fromObj = extractObject(obj, "\"from\"");
        String toObj = extractObject(obj, "\"to\"");
        String fromCell = extractString(fromObj, "cell");
        String fromPort = extractString(fromObj, "port");
        String toCell = extractString(toObj, "cell");
        String toPort = extractString(toObj, "port");
        String loc = formatLoc(extractArray(toObj, "\"loc\""));
        String src = extractFirstStringInArray(extractArray(obj, "\"sources\""));
        steps.add(new CriticalPathStep(idx++, type, delay, totalDelay,
            netName, fromCell, fromPort, toCell, toPort, loc, src));
      }
    }

    List<ModuleStat> modules = parseModuleStatsJson(yosysStatsJson);

    return new FpgaBuildSummary(lut[0], lut[1], ff[0], ff[1], carry[0],
        bramUsed, bramAvail, dsp[0], ioUsed, clocks, totalDelay, logicDelay, routingDelay,
        pathFrom, pathTo, steps, modules);
  }

  public static List<ModuleStat> parseModuleStatsJson(String yosysStatsJson) {
    List<ModuleStat> list = new ArrayList<>();
    if (yosysStatsJson == null || yosysStatsJson.isBlank()) return list;
    String modulesObj = extractObject(yosysStatsJson, "\"modules\"");
    if (modulesObj.isEmpty()) return list;
    Map<String, String> rawModules = splitObjectEntries(modulesObj);
    for (Map.Entry<String, String> entry : rawModules.entrySet()) {
      String rawName = entry.getKey();
      String modName = rawName.startsWith("\\") ? rawName.substring(1) : rawName;
      String body = entry.getValue();
      int cells = extractInt(body, "num_cells");
      int submodules = extractInt(body, "num_submodules");
      int wires = extractInt(body, "num_wires");
      int wireBits = extractInt(body, "num_wire_bits");
      int memories = extractInt(body, "num_memories");
      int memoryBits = extractInt(body, "num_memory_bits");
      String byTypeObj = extractObject(body, "\"num_cells_by_type\"");
      Map<String, Integer> cellsByType = parseIntMap(byTypeObj);
      int ffs = 0;
      for (Map.Entry<String, Integer> ct : cellsByType.entrySet()) {
        String t = ct.getKey();
        if (t.startsWith("$dff") || t.startsWith("$adff") || t.startsWith("$sdff")
            || t.startsWith("$aldff") || t.startsWith("$dlatch") || t.startsWith("FD")) {
          ffs += ct.getValue();
        }
      }
      boolean wrapper = isWrapperModule(modName);
      list.add(new ModuleStat(modName, wrapper, cells, submodules, wires, wireBits,
          memories, memoryBits, ffs, cellsByType));
    }
    list.sort(Comparator.comparing(ModuleStat::isBoardWrapper)
        .thenComparing(Comparator.comparingInt(ModuleStat::getCells).reversed()));
    return list;
  }

  private static boolean isWrapperModule(String name) {
    return name.endsWith("_LoongSimBoardTop")
        || name.endsWith("_LoongSimTop")
        || name.equals("LoongSimClockTree")
        || name.equals("LogisimClockComponent")
        || name.equals("LogisimClockComponent_LoongSim");
  }

  public int getLutUsed() { return lutUsed; }
  public int getLutAvailable() { return lutAvailable; }
  public int getFfUsed() { return ffUsed; }
  public int getFfAvailable() { return ffAvailable; }
  public int getCarryUsed() { return carryUsed; }
  public int getBramUsed() { return bramUsed; }
  public int getBramAvailable() { return bramAvailable; }
  public int getDspUsed() { return dspUsed; }
  public int getIoUsed() { return ioUsed; }
  public List<ClockTiming> getClocks() { return clocks; }
  public boolean isCombinationalOnly() { return clocks.isEmpty(); }
  public double getTotalDelayNs() { return totalDelayNs; }
  public double getLogicDelayNs() { return logicDelayNs; }
  public double getRoutingDelayNs() { return routingDelayNs; }
  public String getCriticalPathFrom() { return criticalPathFrom; }
  public String getCriticalPathTo() { return criticalPathTo; }
  public List<CriticalPathStep> getCriticalPathSteps() { return criticalPathSteps; }
  public List<ModuleStat> getModuleStats() { return moduleStats; }

  public boolean allClocksPassed() {
    for (ClockTiming clock : clocks) {
      if (!clock.isPassed()) return false;
    }
    return true;
  }

  public ClockTiming getWorstClock() {
    ClockTiming worst = null;
    for (ClockTiming clock : clocks) {
      if (worst == null || clock.getMarginMHz() < worst.getMarginMHz()) {
        worst = clock;
      }
    }
    return worst;
  }

  public String formatTimingHeadline() {
    if (isCombinationalOnly()) {
      return "纯组合逻辑电路（无时钟约束，已完成布局布线）";
    }
    ClockTiming worst = getWorstClock();
    String delayInfo = totalDelayNs > 0
        ? String.format(Locale.US, "（关键路径 %.2f ns：逻辑 %.2f ns / 布线 %.2f ns）",
            totalDelayNs, logicDelayNs, routingDelayNs)
        : "";
    if (worst.isPassed()) {
      return String.format(Locale.US, "目标 %.1f MHz → 估算最高 %.2f MHz%s",
          worst.getConstraintMHz(), worst.getAchievedMHz(), delayInfo);
    }
    return String.format(Locale.US, "目标 %.1f MHz → 估算最高 %.2f MHz（建议降低时钟或优化长组合路径）",
        worst.getConstraintMHz(), worst.getAchievedMHz());
  }

  public String formatResourceSummary() {
    return String.format(Locale.US,
        "LUT: %s  ｜  触发器 FF: %s  ｜  进位链 CARRY4: %d  ｜  BRAM: %d  ｜  IO: %d%s",
        formatUsage(lutUsed, lutAvailable),
        formatUsage(ffUsed, ffAvailable),
        carryUsed,
        bramUsed,
        ioUsed,
        dspUsed > 0 ? "  ｜  DSP48: " + dspUsed : "");
  }

  public List<String> toLogLines() {
    List<String> lines = new ArrayList<>();
    lines.add("[结果摘要] 时序: " + (isCombinationalOnly() ? "纯组合逻辑"
        : (allClocksPassed() ? "通过" : "不满足")) + " — " + formatTimingHeadline());
    lines.add("[结果摘要] 资源: " + formatResourceSummary());
    return lines;
  }

  private static String formatUsage(int used, int available) {
    if (available <= 0) return String.valueOf(used);
    double pct = (used * 100.0) / available;
    return String.format(Locale.US, "%,d / %,d (%.2f%%)", used, available, pct);
  }

  private static int[] parseResource(String utilBlock, String name) {
    if (utilBlock.isEmpty()) return new int[] {0, 0};
    Pattern p = Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\\{([^{}]*)\\}");
    Matcher m = p.matcher(utilBlock);
    if (!m.find()) return new int[] {0, 0};
    String body = m.group(1);
    return new int[] {extractInt(body, "used"), extractInt(body, "available")};
  }

  private static int extractInt(String body, String key) {
    Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(\\d+)").matcher(body);
    return m.find() ? Integer.parseInt(m.group(1)) : 0;
  }

  private static List<ClockTiming> parseClocks(String fmaxBlock) {
    List<ClockTiming> result = new ArrayList<>();
    if (fmaxBlock.isEmpty()) return result;
    Pattern p = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\\{([^{}]*)\\}");
    Matcher m = p.matcher(fmaxBlock);
    while (m.find()) {
      String name = m.group(1);
      String body = m.group(2);
      double achieved = extractDouble(body, "achieved");
      double constraint = extractDouble(body, "constraint");
      if (achieved > 0 || constraint > 0) {
        result.add(new ClockTiming(name, achieved, constraint));
      }
    }
    return result;
  }

  private static double extractDouble(String body, String key) {
    Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*([0-9.eE+-]+)").matcher(body);
    return m.find() ? Double.parseDouble(m.group(1)) : 0.0;
  }

  private static String extractString(String body, String key) {
    if (body.isEmpty()) return "";
    Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        .matcher(body);
    return m.find() ? unescapeJson(m.group(1)) : "";
  }

  private static String formatLoc(String locArray) {
    if (locArray.isEmpty()) return "";
    Matcher m = Pattern.compile("(\\d+)\\s*,\\s*(\\d+)").matcher(locArray);
    return m.find() ? "(" + m.group(1) + ", " + m.group(2) + ")" : "";
  }

  private static String extractFirstStringInArray(String array) {
    if (array.isEmpty()) return "";
    Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(array);
    return m.find() ? unescapeJson(m.group(1)) : "";
  }

  private static Map<String, Integer> parseIntMap(String obj) {
    Map<String, Integer> map = new LinkedHashMap<>();
    if (obj.isEmpty()) return map;
    Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*(\\d+)").matcher(obj);
    while (m.find()) {
      map.put(unescapeJson(m.group(1)), Integer.parseInt(m.group(2)));
    }
    return map;
  }

  private static String unescapeJson(String s) {
    return s.replace("\\\\", "\\").replace("\\\"", "\"");
  }

  private static List<String> splitArrayObjects(String array) {
    List<String> result = new ArrayList<>();
    if (array.isEmpty()) return result;
    boolean inString = false;
    boolean escaped = false;
    for (int i = 0; i < array.length(); i++) {
      char c = array.charAt(i);
      if (inString) {
        if (escaped) escaped = false;
        else if (c == '\\') escaped = true;
        else if (c == '"') inString = false;
        continue;
      }
      if (c == '"') {
        inString = true;
      } else if (c == '{') {
        String obj = extractBalanced(array, i, '{', '}');
        if (!obj.isEmpty()) {
          result.add(obj);
          i += obj.length() - 1;
        }
      }
    }
    return result;
  }

  private static Map<String, String> splitObjectEntries(String obj) {
    Map<String, String> result = new LinkedHashMap<>();
    if (obj.length() < 2) return result;
    int i = 1;
    while (i < obj.length() - 1) {
      while (i < obj.length() - 1 && (Character.isWhitespace(obj.charAt(i)) || obj.charAt(i) == ',')) {
        i++;
      }
      if (i >= obj.length() - 1 || obj.charAt(i) != '"') break;
      String key = readJsonString(obj, i);
      i += key.length() + 2;
      // advance past actual raw string length by finding closing quote
      int colon = obj.indexOf(':', i - key.length());
      if (colon < 0) break;
      i = colon + 1;
      while (i < obj.length() - 1 && Character.isWhitespace(obj.charAt(i))) i++;
      if (i < obj.length() - 1 && obj.charAt(i) == '{') {
        String val = extractBalanced(obj, i, '{', '}');
        if (val.isEmpty()) break;
        result.put(unescapeJson(key), val);
        i += val.length();
      } else {
        break;
      }
    }
    return result;
  }

  private static String readJsonString(String text, int quoteStart) {
    StringBuilder sb = new StringBuilder();
    boolean escaped = false;
    for (int i = quoteStart + 1; i < text.length(); i++) {
      char c = text.charAt(i);
      if (escaped) {
        sb.append('\\').append(c);
        escaped = false;
      } else if (c == '\\') {
        escaped = true;
      } else if (c == '"') {
        return sb.toString();
      } else {
        sb.append(c);
      }
    }
    return sb.toString();
  }

  private static String extractObject(String json, String key) {
    int idx = json.indexOf(key);
    if (idx < 0) return "";
    int brace = json.indexOf('{', idx + key.length());
    if (brace < 0) return "";
    return extractBalanced(json, brace, '{', '}');
  }

  private static String extractArray(String json, String key) {
    int idx = json.indexOf(key);
    if (idx < 0) return "";
    int bracket = json.indexOf('[', idx + key.length());
    if (bracket < 0) return "";
    return extractBalanced(json, bracket, '[', ']');
  }

  private static String extractFirstArrayObject(String json, String key) {
    String arr = extractArray(json, key);
    int brace = arr.indexOf('{');
    if (brace < 0) return "";
    return extractBalanced(arr, brace, '{', '}');
  }

  private static String extractBalanced(String text, int start, char open, char close) {
    int depth = 0;
    boolean inString = false;
    boolean escaped = false;
    for (int i = start; i < text.length(); i++) {
      char c = text.charAt(i);
      if (inString) {
        if (escaped) escaped = false;
        else if (c == '\\') escaped = true;
        else if (c == '"') inString = false;
        continue;
      }
      if (c == '"') {
        inString = true;
      } else if (c == open) {
        depth++;
      } else if (c == close) {
        depth--;
        if (depth == 0) {
          return text.substring(start, i + 1);
        }
      }
    }
    return "";
  }
}
