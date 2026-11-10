package cn.labzen.web.apt.internal;

/**
 * 手写 JSON 字符串转义工具（T2.5 转义内核）。
 * <p>
 * 覆盖 RFC 8259 要求的控制字符转义，并对 JavaScript 不友好的 U+2028 / U+2029 行/段分隔符做转义，
 * 保证生成的元数据 JSON 既能被 Jackson 解析，也能安全嵌入前端。
 */
public final class JsonEscape {

  private JsonEscape() {
  }

  public static String escape(String value) {
    if (value == null) {
      return null;
    }
    StringBuilder sb = new StringBuilder(value.length() + 16);
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      switch (c) {
        case '"' -> sb.append("\\\"");
        case '\\' -> sb.append("\\\\");
        case '\b' -> sb.append("\\b");
        case '\f' -> sb.append("\\f");
        case '\n' -> sb.append("\\n");
        case '\r' -> sb.append("\\r");
        case '\t' -> sb.append("\\t");
        default -> {
          if (c <= 0x1F) {
            sb.append(String.format("\\u%04x", (int) c));
          } else if (c == '\u2028') {
            sb.append("\\u2028");
          } else if (c == '\u2029') {
            sb.append("\\u2029");
          } else {
            sb.append(c);
          }
        }
      }
    }
    return sb.toString();
  }
}
