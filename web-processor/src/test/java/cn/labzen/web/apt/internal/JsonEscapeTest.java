package cn.labzen.web.apt.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * T0.2 门禁验证：手写 JSON 转义的完整性。
 * <p>
 * 覆盖退格、换页等 C0 控制字符与 U+2028 / U+2029，并断言转义后的字符串能被 Jackson 正确往返解析。
 * <p>
 * 为避免源码中出现反斜杠转义，特殊字符一律用 char 字面量拼接构造。
 */
public class JsonEscapeTest {

  private final ObjectMapper mapper = new ObjectMapper();

  private static String s(char... cs) {
    return new String(cs);
  }

  @Test
  public void escapesControlAndSpecialCharactersAndRoundTripsViaJackson() throws Exception {
    List<String> cases = List.of(
        s('l', 'i', 'n', 'e', '1', (char) 10, 'l', 'i', 'n', 'e', '2'),
        s('t', 'a', 'b', (char) 9, 'h', 'e', 'r', 'e'),
        s('q', 'u', 'o', 't', 'e', (char) 34, 'i', 'n', 's', 'i', 'd', 'e'),
        s('b', 'a', 'c', 'k', 's', 'l', 'a', 's', 'h', (char) 92, 'x'),
        s('b', 'e', 'l', 'l', (char) 7),
        s('f', 'o', 'r', 'm', (char) 12),
        s('a', (char) 0x2028, 'b', (char) 0x2029, 'c')
    );

    for (String original : cases) {
      String escaped = JsonEscape.escape(original);
      String wrapped = s((char) 34) + escaped + s((char) 34);
      String roundTrip = mapper.readValue(wrapped, String.class);
      Assertions.assertEquals(original, roundTrip, "Jackson 往返应还原原串");
    }
  }

  @Test
  public void escapesAllC0ControlCharacters() {
    for (int cp = 0; cp <= 0x1F; cp++) {
      String original = String.valueOf((char) cp);
      String escaped = JsonEscape.escape(original);
      Assertions.assertFalse(escaped.contains(original),
          s('c', 'o', 'n', 't', 'r', 'o', 'l', ' ', '0', 'x') + "%02x".formatted(cp) + s(' ', 'm', 'u', 's', 't', ' ', 'e', 's', 'c', 'a', 'p', 'e'));
      switch (cp) {
        case 8 -> Assertions.assertEquals(s((char) 92, 'b'), escaped);
        case 12 -> Assertions.assertEquals(s((char) 92, 'f'), escaped);
        case 10 -> Assertions.assertEquals(s((char) 92, 'n'), escaped);
        case 13 -> Assertions.assertEquals(s((char) 92, 'r'), escaped);
        case 9 -> Assertions.assertEquals(s((char) 92, 't'), escaped);
        default -> Assertions.assertEquals(s((char) 92, 'u') + "%04x".formatted(cp), escaped);
      }
    }
  }

  @Test
  public void escapesUnicodeLineAndParagraphSeparators() throws Exception {
    String original = s('a', (char) 0x2028, 'b', (char) 0x2029, 'c');
    String escaped = JsonEscape.escape(original);
    Assertions.assertTrue(escaped.contains(s((char) 92, 'u', '2', '0', '2', '8')), "应转义 U+2028");
    Assertions.assertTrue(escaped.contains(s((char) 92, 'u', '2', '0', '2', '9')), "应转义 U+2029");

    String roundTrip = mapper.readValue(s((char) 34) + escaped + s((char) 34), String.class);
    Assertions.assertEquals(original, roundTrip);
  }

  @Test
  public void escapesQuotationAndReverseSolidus() {
    Assertions.assertEquals(s((char) 92, (char) 34), JsonEscape.escape(s((char) 34)));
    Assertions.assertEquals(s((char) 92, (char) 92), JsonEscape.escape(s((char) 92)));
    Assertions.assertEquals(s('a', (char) 92, (char) 34, 'b', (char) 92, (char) 92, 'c'),
        JsonEscape.escape(s('a', (char) 34, 'b', (char) 92, 'c')));
  }
}
