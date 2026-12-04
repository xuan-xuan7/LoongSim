package com.cburch.logisim.fpga.loongsim;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Keep successful outputs tied to the exact exported sources and constraints. */
final class FpgaBuildArtifacts {
  static final String DEFAULT_BITSTREAM = "design.bit";

  private FpgaBuildArtifacts() {}

  static void clearImplementation(Path directory) throws IOException {
    Path stamp = directory.resolve("implementation.properties");
    if (Files.isRegularFile(stamp)) {
      Properties state = new Properties();
      try (InputStream stream = Files.newInputStream(stamp)) { state.load(stream); }
      String bitstream = state.getProperty("bitstream", DEFAULT_BITSTREAM);
      if (isSimpleFileName(bitstream)) Files.deleteIfExists(directory.resolve(bitstream));
    }
    for (String name : List.of("implementation.properties", DEFAULT_BITSTREAM, "design.frames", "design.fasm",
        "routed.json", "timing.json", "implementation.xdc")) Files.deleteIfExists(directory.resolve(name));
  }

  static void clearSynthesis(Path directory) throws IOException {
    clearImplementation(directory);
    Files.deleteIfExists(directory.resolve("synthesis.properties"));
    Files.deleteIfExists(directory.resolve("yosys-netlist.json"));
    Files.deleteIfExists(directory.resolve("yosys-stats.json"));
  }

  static void recordSynthesis(Path directory) throws IOException {
    record(directory, "synthesis.properties", "yosys-netlist.json", null);
  }

  static void recordImplementation(Path directory) throws IOException {
    recordImplementation(directory, DEFAULT_BITSTREAM);
  }

  static void recordImplementation(Path directory, String bitstreamName) throws IOException {
    String bitFile = isSimpleFileName(bitstreamName) ? bitstreamName : DEFAULT_BITSTREAM;
    verifySynthesis(directory);
    record(directory, "implementation.properties", bitFile, bitFile);
  }

  static void verifySynthesis(Path directory) throws IOException {
    verify(directory, "synthesis.properties", "yosys-netlist.json");
  }

  static void verifyImplementation(Path directory) throws IOException {
    verifiedBitstream(directory);
  }

  static Path verifiedBitstream(Path directory) throws IOException {
    verifySynthesis(directory);
    Path stamp = directory.resolve("implementation.properties");
    requireOutput(stamp);
    Properties state = new Properties();
    try (InputStream stream = Files.newInputStream(stamp)) { state.load(stream); }
    String bitstream = state.getProperty("bitstream", DEFAULT_BITSTREAM);
    if (!isSimpleFileName(bitstream)) {
      throw new IOException("位流记录无效，请重新综合并生成位流");
    }
    verify(directory, "implementation.properties", bitstream);
    return directory.resolve(bitstream);
  }

  private static boolean isSimpleFileName(String name) {
    return name != null && !name.isBlank() && !name.contains("/") && !name.contains("\\");
  }

  private static void record(Path directory, String stamp, String artifact, String bitstreamName)
      throws IOException {
    Path output = directory.resolve(artifact);
    requireOutput(output);
    Properties state = new Properties();
    state.setProperty("device", LoongSimBoardCatalog.DEVICE);
    state.setProperty("inputs", inputDigest(directory));
    state.setProperty("output", digest(Files.readAllBytes(output)));
    if (bitstreamName != null) state.setProperty("bitstream", bitstreamName);
    try (OutputStream stream = Files.newOutputStream(directory.resolve(stamp))) {
      state.store(stream, "LoongSim successful FPGA stage");
    }
  }

  private static void verify(Path directory, String stamp, String artifact) throws IOException {
    requireOutput(directory.resolve(stamp));
    requireOutput(directory.resolve(artifact));
    Properties state = new Properties();
    try (InputStream stream = Files.newInputStream(directory.resolve(stamp))) { state.load(stream); }
    if (!LoongSimBoardCatalog.DEVICE.equals(state.getProperty("device"))
        || !inputDigest(directory).equals(state.getProperty("inputs"))
        || !digest(Files.readAllBytes(directory.resolve(artifact))).equals(state.getProperty("output"))) {
      throw new IOException("源文件、约束或生成结果已改变，请重新综合并生成位流");
    }
  }

  static String inputDigest(Path directory) throws IOException {
    MessageDigest digest = sha256();
    List<Path> inputs = new ArrayList<>();
    for (String name : List.of("top-module.txt", "sources.list", "constraints.xdc")) inputs.add(directory.resolve(name));
    inputs.addAll(LoongSimFpgaFlow.readSourceList(directory));
    for (Path input : inputs) {
      requireOutput(input);
      digest.update(directory.relativize(input).toString().replace('\\', '/').getBytes(StandardCharsets.UTF_8));
      digest.update((byte) 0);
      digest.update(Files.readAllBytes(input));
      digest.update((byte) 0);
    }
    return hex(digest.digest());
  }

  static void requireOutput(Path path) throws IOException {
    if (!Files.isRegularFile(path) || Files.size(path) == 0) throw new IOException("缺少有效的生成结果: " + path);
  }

  private static MessageDigest sha256() {
    try { return MessageDigest.getInstance("SHA-256"); }
    catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
  }

  private static String digest(byte[] bytes) { return hex(sha256().digest(bytes)); }
  private static String hex(byte[] bytes) {
    StringBuilder result = new StringBuilder();
    for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
    return result.toString();
  }
}
