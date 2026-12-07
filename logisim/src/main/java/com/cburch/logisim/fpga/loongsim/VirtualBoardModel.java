package com.cburch.logisim.fpga.loongsim;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.circuit.Simulator;
import com.cburch.logisim.circuit.SubcircuitFactory;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.fpga.data.ComponentMapInformationContainer;
import com.cburch.logisim.fpga.designrulecheck.BubbleInformationContainer;
import com.cburch.logisim.fpga.designrulecheck.CorrectLabel;
import com.cburch.logisim.fpga.designrulecheck.Netlist;
import com.cburch.logisim.fpga.designrulecheck.NetlistComponent;
import com.cburch.logisim.fpga.hdlgenerator.HDLGeneratorFactory;
import com.cburch.logisim.instance.InstanceDataSingleton;
import com.cburch.logisim.instance.InstanceState;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.std.io.Button;
import com.cburch.logisim.std.io.DipSwitch;
import com.cburch.logisim.std.io.HexDigit;
import com.cburch.logisim.std.io.Led;
import com.cburch.logisim.std.io.SevenSegment;
import com.cburch.logisim.std.wiring.Pin;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Live simulation bridge between Logisim circuit state and the virtual FPGA board UI.
 * All internal circuit semantics are uniformly active-high across platforms.
 */
public final class VirtualBoardModel {
  private static final class SignalBit {
    final Component component;
    final int bitIndex;
    final String label;
    final List<String> subcircuitPath;

    SignalBit(Component component, int bitIndex, String label, List<String> subcircuitPath) {
      this.component = component;
      this.bitIndex = bitIndex;
      this.label = label;
      this.subcircuitPath = subcircuitPath == null ? Collections.emptyList() : subcircuitPath;
    }
  }

  private static final class DisplayBinding {
    final boolean hexMode;
    final SignalBit[] segmentBits = new SignalBit[7];
    final SignalBit[] hexBits = new SignalBit[4];
    Component hexDigitComponent;
    List<String> hexDigitPath = Collections.emptyList();

    DisplayBinding(boolean hexMode) {
      this.hexMode = hexMode;
    }
  }

  private final Circuit circuit;
  private final CircuitState circuitState;
  private final Simulator simulator;
  private final FpgaTargetPlatform platform;
  private final Map<String, SignalBit> inputBits = new LinkedHashMap<>();
  private final Map<String, SignalBit> outputBits = new LinkedHashMap<>();
  private final Map<Integer, DisplayBinding> displays = new LinkedHashMap<>();
  private final Map<String, String> labels = new LinkedHashMap<>();

  public VirtualBoardModel(Circuit circuit, CircuitState circuitState, Simulator simulator,
      List<FpgaPort> ports, Map<String, String> mappings, FpgaTargetPlatform platform)
      throws IOException {
    this.circuit = Objects.requireNonNull(circuit, "circuit");
    this.circuitState = Objects.requireNonNull(circuitState, "circuitState");
    this.simulator = simulator;
    this.platform = platform == null ? FpgaTargetPlatform.LOONGSON_BOX : platform;
    Objects.requireNonNull(circuit, "circuit");
    Objects.requireNonNull(ports, "ports");
    Objects.requireNonNull(mappings, "mappings");

    Map<String, Component> topPins = indexTopPins(circuit);
    Map<Integer, SignalBit> inputBubbles = new HashMap<>();
    Map<Integer, SignalBit> outputBubbles = new HashMap<>();
    indexBubbles(circuit, inputBubbles, outputBubbles);

    List<FpgaPort> targets = FpgaPortMapping.targets(ports, mappings);
    for (FpgaPort target : targets) {
      String resource = mappings.get(target.getName());
      if (resource == null) continue;
      if (LoongSimBoardCatalog.isDisplay(resource)) {
        bindDisplay(target, resource, topPins, outputBubbles);
      } else if (target.getDirection() == FpgaResource.Direction.INPUT) {
        bindFlatSignals(target, resource, topPins, inputBubbles, inputBits);
      } else if (target.getDirection() == FpgaResource.Direction.OUTPUT) {
        bindFlatSignals(target, resource, topPins, outputBubbles, outputBits);
      }
    }
  }

  public FpgaTargetPlatform getPlatform() {
    return platform;
  }

  public boolean isMapped(String resourceId) {
    if (resourceId == null) return false;
    if (LoongSimBoardCatalog.isDisplay(resourceId)) {
      return displays.containsKey(LoongSimBoardCatalog.displayPosition(resourceId));
    }
    return inputBits.containsKey(resourceId) || outputBits.containsKey(resourceId);
  }

  public boolean isMomentaryInput(String resourceId) {
    if (resourceId == null) return false;
    return resourceId.equals("resetn")
        || resourceId.equals("reset_btn")
        || resourceId.equals("clock_btn")
        || resourceId.startsWith("btn_step[")
        || resourceId.startsWith("touch_btn[")
        || LoongSimBoardCatalog.isKeypadKey(resourceId);
  }

  public String getPortLabel(String resourceId) {
    return labels.getOrDefault(resourceId, "");
  }

  public boolean isInputHigh(String resourceId) {
    SignalBit sig = inputBits.get(resourceId);
    if (sig == null) return false;
    return readBit(sig) == Value.TRUE;
  }

  public void setInput(String resourceId, boolean high) {
    SignalBit sig = inputBits.get(resourceId);
    if (sig == null) return;
    writeInputBit(sig, high);
  }

  public void toggleInput(String resourceId) {
    SignalBit sig = inputBits.get(resourceId);
    if (sig == null) return;
    writeInputBit(sig, readBit(sig) != Value.TRUE);
  }

  public void resetInputs() {
    for (String id : inputBits.keySet()) {
      setInput(id, false);
    }
  }

  public boolean isLedLit(String resourceId) {
    SignalBit sig = outputBits.get(resourceId);
    if (sig == null) return false;
    return readBit(sig) == Value.TRUE;
  }

  public boolean hasDisplay(int digitIndex) {
    return displays.containsKey(digitIndex);
  }

  /** Returns 7 active-high segment states [a, b, c, d, e, f, g]. */
  public boolean[] getDisplaySegments(int digitIndex) {
    boolean[] result = new boolean[7];
    DisplayBinding binding = displays.get(digitIndex);
    if (binding == null) return result;
    if (binding.hexDigitComponent != null) {
      CircuitState targetState = resolveState(binding.hexDigitPath);
      InstanceState state = targetState.getInstanceState(binding.hexDigitComponent);
      Value val = state.getPortValue(0);
      if (val != null && val.isFullyDefined()) {
        int pattern = HexDigit.getSegmentPattern((int) val.toLongValue());
        for (int s = 0; s < 7; s++) {
          result[s] = (pattern & (1 << s)) != 0;
        }
      }
      return result;
    }
    if (binding.hexMode) {
      int nibble = 0;
      for (int bit = 0; bit < 4; bit++) {
        SignalBit sig = binding.hexBits[bit];
        if (sig == null) return result;
        Value v = readBit(sig);
        if (v != Value.TRUE && v != Value.FALSE) return result;
        if (v == Value.TRUE) nibble |= (1 << bit);
      }
      int pattern = HexDigit.getSegmentPattern(nibble);
      for (int s = 0; s < 7; s++) {
        result[s] = (pattern & (1 << s)) != 0;
      }
      return result;
    }
    for (int s = 0; s < 7; s++) {
      SignalBit sig = binding.segmentBits[s];
      if (sig != null && readBit(sig) == Value.TRUE) {
        result[s] = true;
      }
    }
    return result;
  }

  private void bindFlatSignals(FpgaPort target, String resource, Map<String, Component> topPins,
      Map<Integer, SignalBit> bubbles, Map<String, SignalBit> dest) {
    for (int offset = 0; offset < target.getWidth(); offset++) {
      String resId = target.getWidth() == 1 ? resource : resource + "[" + offset + "]";
      SignalBit sig = resolveSignalBit(target, offset, topPins, bubbles);
      if (sig != null) {
        dest.put(resId, sig);
        labels.put(resId, sig.label);
      }
    }
  }

  private void bindDisplay(FpgaPort target, String resource, Map<String, Component> topPins,
      Map<Integer, SignalBit> outputBubbles) {
    int pos = LoongSimBoardCatalog.displayPosition(resource);
    if (LoongSimBoardCatalog.isHexDisplay(resource) && !target.isDecodedHexDisplay()) {
      DisplayBinding binding = displays.computeIfAbsent(pos, k -> new DisplayBinding(true));
      for (int bit = 0; bit < Math.min(4, target.getWidth()); bit++) {
        binding.hexBits[bit] = resolveSignalBit(target, bit, topPins, outputBubbles);
      }
      labels.put("digit[" + pos + "]", target.getDisplayName());
      return;
    }
    DisplayBinding binding = displays.computeIfAbsent(pos, k -> new DisplayBinding(false));
    int segment = LoongSimBoardCatalog.displaySegment(resource);
    if (segment >= 0 && segment < 7) {
      SignalBit sig = resolveSignalBit(target, 0, topPins, outputBubbles);
      binding.segmentBits[segment] = sig;
      if (sig != null) labels.put("digit[" + pos + "]", sig.label);
      return;
    }
    for (int offset = 0; offset < target.getWidth(); offset++) {
      SignalBit sig = resolveSignalBit(target, offset, topPins, outputBubbles);
      if (sig != null && sig.component.getFactory() instanceof HexDigit) {
        binding.hexDigitComponent = sig.component;
        binding.hexDigitPath = sig.subcircuitPath;
        labels.put("digit[" + pos + "]", target.getDisplayName());
        return;
      }
      int named = LoongSimBoardCatalog.segmentForBit(target, offset);
      if (named >= 0 && named < 7) {
        binding.segmentBits[named] = sig;
      }
    }
    labels.put("digit[" + pos + "]", target.getDisplayName());
  }

  private SignalBit resolveSignalBit(FpgaPort target, int offset, Map<String, Component> topPins,
      Map<Integer, SignalBit> bubbles) {
    int absBit = target.getLowBit() + offset;
    String base = target.getBaseName();
    if (HDLGeneratorFactory.LocalInputBubbleBusname.equals(base)
        || HDLGeneratorFactory.LocalOutputBubbleBusname.equals(base)) {
      SignalBit bubble = bubbles.get(absBit);
      if (bubble != null) return bubble;
    }
    Component pin = topPins.get(base);
    if (pin == null) return null;
    String bitLabel = target.getBitLabels().get(absBit);
    if (bitLabel == null || bitLabel.isEmpty()) bitLabel = target.getDisplayName();
    return new SignalBit(pin, absBit, bitLabel, Collections.emptyList());
  }

  private CircuitState resolveState(List<String> subcircuitPath) {
    CircuitState base = circuitState;
    if (simulator != null) {
      CircuitState live = simulator.getCircuitState();
      if (live != null && live.getCircuit() == circuit) {
        base = live;
      }
    }
    if (subcircuitPath == null || subcircuitPath.isEmpty()) {
      return base;
    }
    CircuitState cur = base;
    for (String seg : subcircuitPath) {
      if (cur == null) break;
      Component match = null;
      for (Component comp : cur.getCircuit().getNonWires()) {
        if (comp.getFactory() instanceof SubcircuitFactory) {
          String raw = comp.getAttributeSet().containsAttribute(StdAttr.LABEL)
              ? comp.getAttributeSet().getValue(StdAttr.LABEL) : "";
          String corrected = CorrectLabel.getCorrectLabel(raw == null ? "" : raw);
          if (seg.equals(corrected)) {
            match = comp;
            break;
          }
        }
      }
      if (match == null) {
        return cur;
      }
      cur = ((SubcircuitFactory) match.getFactory()).getSubstate(cur, match);
    }
    return cur != null ? cur : base;
  }

  private Value readBit(SignalBit sig) {
    Component comp = sig.component;
    CircuitState targetState = resolveState(sig.subcircuitPath);
    InstanceState state = targetState.getInstanceState(comp);
    if (comp.getFactory() instanceof Pin) {
      Pin pinFactory = (Pin) comp.getFactory();
      Value v = pinFactory.getValue(state);
      return sig.bitIndex < v.getWidth() ? v.get(sig.bitIndex) : Value.UNKNOWN;
    }
    if (comp.getFactory() instanceof Led) {
      return state.getPortValue(0);
    }
    if (comp.getFactory() instanceof Button) {
      InstanceDataSingleton data = (InstanceDataSingleton) state.getData();
      return data == null ? Value.FALSE : (Value) data.getValue();
    }
    if (comp.getFactory() instanceof DipSwitch) {
      return DipSwitch.getBit(state, sig.bitIndex) ? Value.TRUE : Value.FALSE;
    }
    if (comp.getFactory() instanceof SevenSegment) {
      return state.getPortValue(sig.bitIndex);
    }
    return Value.UNKNOWN;
  }

  private void writeInputBit(SignalBit sig, boolean high) {
    Component comp = sig.component;
    CircuitState targetState = resolveState(sig.subcircuitPath);
    InstanceState state = targetState.getInstanceState(comp);
    if (comp.getFactory() instanceof Pin) {
      Pin pinFactory = (Pin) comp.getFactory();
      Value cur = pinFactory.getValue(state);
      Value[] bits = cur.getAll();
      for (int i = 0; i < bits.length; i++) {
        if (bits[i] != Value.TRUE && bits[i] != Value.FALSE) bits[i] = Value.FALSE;
      }
      if (sig.bitIndex >= 0 && sig.bitIndex < bits.length) {
        bits[sig.bitIndex] = high ? Value.TRUE : Value.FALSE;
      }
      pinFactory.setValue(state, Value.create(bits));
      state.fireInvalidated();
      targetState.markComponentAsDirty(comp);
    } else if (comp.getFactory() instanceof Button) {
      Value val = high ? Value.TRUE : Value.FALSE;
      InstanceDataSingleton data = (InstanceDataSingleton) state.getData();
      if (data == null) state.setData(new InstanceDataSingleton(val));
      else data.setValue(val);
      state.fireInvalidated();
      targetState.markComponentAsDirty(comp);
    } else if (comp.getFactory() instanceof DipSwitch) {
      DipSwitch.setBit(state, sig.bitIndex, high);
      targetState.markComponentAsDirty(comp);
    }
    if (simulator != null) {
      simulator.requestPropagate();
    }
  }

  private static Map<String, Component> indexTopPins(Circuit circuit) {
    Map<String, Component> map = new HashMap<>();
    for (Component comp : circuit.getNonWires()) {
      if (comp.getFactory() instanceof Pin) {
        String raw = comp.getAttributeSet().containsAttribute(StdAttr.LABEL)
            ? comp.getAttributeSet().getValue(StdAttr.LABEL) : "";
        String corrected = CorrectLabel.getCorrectLabel(raw);
        if (!corrected.isEmpty()) map.put(corrected, comp);
      }
    }
    return map;
  }

  private static void indexBubbles(Circuit circuit, Map<Integer, SignalBit> inputBubbles,
      Map<Integer, SignalBit> outputBubbles) {
    Netlist netlist = circuit.getNetList();
    for (Map.Entry<ArrayList<String>, NetlistComponent> entry :
        netlist.GetMappableResources(new ArrayList<>(), false).entrySet()) {
      NetlistComponent nc = entry.getValue();
      BubbleInformationContainer ids = nc.GetGlobalBubbleId(entry.getKey());
      if (ids == null) continue;
      Component comp = nc.GetComponent();
      ComponentMapInformationContainer info = nc.GetMapInformationContainer();
      String raw = comp.getAttributeSet().containsAttribute(StdAttr.LABEL)
          ? comp.getAttributeSet().getValue(StdAttr.LABEL) : "";
      String baseLabel = raw.isEmpty() ? comp.getFactory().getDisplayName() : raw;
      List<String> path = entry.getKey().size() <= 1
          ? Collections.emptyList()
          : Collections.unmodifiableList(new ArrayList<>(entry.getKey().subList(0, entry.getKey().size() - 1)));
      if (ids.GetInputStartIndex() >= 0) {
        for (int i = 0; i < info.GetNrOfInports(); i++) {
          String lbl = info.GetNrOfInports() == 1 ? baseLabel : baseLabel + "[" + info.GetInportLabel(i) + "]";
          inputBubbles.put(ids.GetInputStartIndex() + i, new SignalBit(comp, i, lbl, path));
        }
      }
      if (ids.GetOutputStartIndex() >= 0) {
        for (int i = 0; i < info.GetNrOfOutports(); i++) {
          String lbl = info.GetNrOfOutports() == 1 ? baseLabel : baseLabel + "[" + info.GetOutportLabel(i) + "]";
          outputBubbles.put(ids.GetOutputStartIndex() + i, new SignalBit(comp, i, lbl, path));
        }
      }
    }
  }
}
