/* This file is part of LoongSim, distributed under the GNU GPL version 3 or later. */
package com.cburch.logisim.std.arith;

import static org.junit.Assert.assertEquals;

import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Value;
import org.junit.Test;

public class ArithBugsTest {
  @Test
  public void signedDividerDoesNotSignExtendLowerDividendWhenUpperIsConnected() {
    BitWidth w8 = BitWidth.create(8);
    // (0x01 << 8) | 0x80 = +384; 384 / 2 = 192 (0xC0), rem = 0
    Value[] res1 = Divider.computeResult(
        w8, Value.createKnown(w8, 0x80), Value.createKnown(w8, 2), Value.createKnown(w8, 1), false);
    assertEquals(0xC0L, res1[0].toLongValue());
    assertEquals(0L, res1[1].toLongValue());

    // (0xFF << 8) | 0xF6 = -10; -10 / 2 = -5 (0xFB), rem = 0
    Value[] res2 = Divider.computeResult(
        w8, Value.createKnown(w8, 0xF6), Value.createKnown(w8, 2), Value.createKnown(w8, 0xFF), false);
    assertEquals(0xFBL, res2[0].toLongValue());
    assertEquals(0L, res2[1].toLongValue());
  }

  @Test
  public void signedDividerSignExtendsDividendWhenUpperIsUnconnected() {
    BitWidth w8 = BitWidth.create(8);
    // -10 (0xF6) / 2 = -5 (0xFB), rem = 0
    Value[] res = Divider.computeResult(
        w8, Value.createKnown(w8, 0xF6), Value.createKnown(w8, 2), Value.NIL, false);
    assertEquals(0xFBL, res[0].toLongValue());
    assertEquals(0L, res[1].toLongValue());
  }

  @Test
  public void multiplierPartialUnknownSupportsWidthsAbove32() {
    BitWidth w40 = BitWidth.create(40);
    Value[] aBits = new Value[40];
    Value[] bBits = new Value[40];
    for (int i = 0; i < 40; i++) {
      aBits[i] = (i < 36) ? (i == 32 ? Value.TRUE : Value.FALSE) : Value.UNKNOWN;
      bBits[i] = (i == 0) ? Value.TRUE : Value.FALSE;
    }
    Value a = Value.create(aBits);
    Value b = Value.create(bBits);
    Value[] out = Multiplier.computeProduct(w40, a, b, Value.NIL, true);
    // Lower 36 bits are known: (1 << 32) * 1 = 1 << 32, so bit 32 must be TRUE and bit 0 FALSE
    assertEquals(Value.FALSE, out[0].get(0));
    assertEquals(Value.TRUE, out[0].get(32));
    assertEquals(Value.UNKNOWN, out[0].get(36));
  }
}
