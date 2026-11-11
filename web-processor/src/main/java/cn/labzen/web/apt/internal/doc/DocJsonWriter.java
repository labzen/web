package cn.labzen.web.apt.internal.doc;

import cn.labzen.web.apt.internal.JsonEscape;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * T2.5 文档 JSON 写入器。
 * <p>
 * 将 {@link ControllerDoc} 手写序列化为紧凑 JSON 文本（不依赖 Jackson，避免与业务序列化纠缠），并对值做
 * {@link JsonEscape} 转义。生成的 JSON 如需分片（单常量 &lt; 60KB），{@link #chunkRawJson} 在确保不切断转义序列
 * 与代理对的前提下按 UTF-8 字节上限切分，供 web-doc 运行时安全重组。
 */
public final class DocJsonWriter {

  public static final int MAX_CHUNK_BYTES = 59 * 1024;

  private DocJsonWriter() {
  }

  /**
   * 将文档模型序列化为原始 JSON 文本（值为 JSON 转义后的安全字符串）。
   */
  public static String toJson(ControllerDoc doc) {
    StringBuilder sb = new StringBuilder();
    sb.append('{');
    sb.append("\"schemaVersion\":").append(doc.schemaVersion()).append(',');
    sb.append("\"controller\":\"").append(JsonEscape.escape(doc.controller())).append("\",");
    sb.append("\"description\":\"").append(JsonEscape.escape(doc.description())).append("\",");
    sb.append("\"fingerprint\":\"").append(JsonEscape.escape(doc.fingerprint())).append("\",");

    sb.append("\"operations\":[");
    List<OperationDoc> ops = doc.operations();
    for (int i = 0; i < ops.size(); i++) {
      if (i > 0) {
        sb.append(',');
      }
      appendOperation(sb, ops.get(i));
    }
    sb.append("],");

    sb.append("\"schemas\":{");
    boolean firstSchema = true;
    for (Map.Entry<String, SchemaDoc> entry : doc.schemas().entrySet()) {
      if (!firstSchema) {
        sb.append(',');
      }
      firstSchema = false;
      sb.append('"').append(JsonEscape.escape(entry.getKey())).append("\":");
      appendSchema(sb, entry.getValue());
    }
    sb.append('}');

    sb.append('}');
    return sb.toString();
  }

  private static void appendOperation(StringBuilder sb, OperationDoc op) {
    sb.append('{');
    sb.append("\"name\":\"").append(JsonEscape.escape(op.name())).append("\",");
    sb.append("\"summary\":\"").append(JsonEscape.escape(op.summary())).append("\",");
    sb.append("\"description\":\"").append(JsonEscape.escape(op.description())).append("\",");
    sb.append("\"httpMethod\":\"").append(JsonEscape.escape(op.httpMethod())).append("\",");
    sb.append("\"returnType\":\"").append(JsonEscape.escape(op.returnType())).append("\",");
    sb.append("\"parameters\":[");
    List<FieldDoc> params = op.parameters();
    for (int i = 0; i < params.size(); i++) {
      if (i > 0) {
        sb.append(',');
      }
      appendField(sb, params.get(i));
    }
    sb.append(']');
    sb.append('}');
  }

  private static void appendSchema(StringBuilder sb, SchemaDoc schema) {
    sb.append('{');
    sb.append("\"type\":\"").append(JsonEscape.escape(schema.type())).append("\",");
    sb.append("\"description\":\"").append(JsonEscape.escape(schema.description())).append("\",");
    sb.append("\"fields\":[");
    List<FieldDoc> fields = schema.fields();
    for (int i = 0; i < fields.size(); i++) {
      if (i > 0) {
        sb.append(',');
      }
      appendField(sb, fields.get(i));
    }
    sb.append(']');
    List<EnumValueDoc> enumValues = schema.enumValues();
    if (enumValues != null && !enumValues.isEmpty()) {
      sb.append(",\"enumValues\":[");
      for (int i = 0; i < enumValues.size(); i++) {
        if (i > 0) {
          sb.append(',');
        }
        appendEnumValue(sb, enumValues.get(i));
      }
      sb.append(']');
    }
    sb.append('}');
  }

  private static void appendEnumValue(StringBuilder sb, EnumValueDoc ev) {
    sb.append('{');
    sb.append("\"value\":\"").append(JsonEscape.escape(ev.value())).append("\",");
    sb.append("\"description\":\"").append(JsonEscape.escape(ev.description())).append("\"");
    sb.append('}');
  }

  private static void appendField(StringBuilder sb, FieldDoc field) {
    sb.append('{');
    sb.append("\"name\":\"").append(JsonEscape.escape(field.name())).append("\",");
    sb.append("\"type\":\"").append(JsonEscape.escape(field.type())).append("\",");
    sb.append("\"description\":\"").append(JsonEscape.escape(field.description())).append("\"");
    FieldConstraints constraints = field.constraints();
    if (constraints != null) {
      sb.append(",\"constraints\":{");
      boolean first = true;
      if (constraints.required() != null) {
        sb.append("\"required\":").append(constraints.required());
        first = false;
      }
      if (constraints.minLength() != null) {
        if (!first) {
          sb.append(',');
        }
        sb.append("\"minLength\":").append(constraints.minLength());
        first = false;
      }
      if (constraints.maxLength() != null) {
        if (!first) {
          sb.append(',');
        }
        sb.append("\"maxLength\":").append(constraints.maxLength());
        first = false;
      }
      if (constraints.minimum() != null) {
        if (!first) {
          sb.append(',');
        }
        sb.append("\"minimum\":").append(constraints.minimum());
        first = false;
      }
      if (constraints.maximum() != null) {
        if (!first) {
          sb.append(',');
        }
        sb.append("\"maximum\":").append(constraints.maximum());
        first = false;
      }
      if (constraints.pattern() != null) {
        if (!first) {
          sb.append(',');
        }
        sb.append("\"pattern\":\"").append(JsonEscape.escape(constraints.pattern())).append('"');
      }
      sb.append('}');
    }
    sb.append('}');
  }

  /**
   * 将原始 JSON 文本安全切分为多个分片：保证每个分片 UTF-8 字节不超过 {@code maxBytes}，且不在 JSON 转义序列
   * （如引号与反斜杠转义）或代理对内切断。返回的分片为原始文本（未做 Java 转义），
   * 调用方应配合 JavaPoet {@code $S} 逐片写入，由 JavaPoet 负责最终的 Java 字面量转义。
   */
  public static List<String> chunkRawJson(String rawJson, int maxBytes) {
    java.util.List<String> result = new java.util.ArrayList<>();
    StringBuilder cur = new StringBuilder();
    int i = 0;
    int n = rawJson.length();
    while (i < n) {
      char c = rawJson.charAt(i);
      int unitLen = 1;
      if (c == '\\') {
        char next = (i + 1 < n) ? rawJson.charAt(i + 1) : 0;
        unitLen = (next == 'u') ? 6 : 2;
      } else if (Character.isHighSurrogate(c)) {
        unitLen = 2;
      }
      String unit = rawJson.substring(i, Math.min(i + unitLen, n));
      StringBuilder tentative = new StringBuilder(cur).append(unit);
      if (tentative.toString().getBytes(StandardCharsets.UTF_8).length > maxBytes && cur.length() > 0) {
        result.add(cur.toString());
        cur = new StringBuilder(unit);
      } else {
        cur.append(unit);
      }
      i += unitLen;
    }
    if (cur.length() > 0) {
      result.add(cur.toString());
    }
    return result;
  }
}
