package cn.labzen.web.apt.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * 接口标题提取规则：开发者写普通注释即可产出中文 summary。
 */
class DocumentProcessorTest {

  @Test
  void summaryShouldUseFirstChineseSentence() {
    assertEquals("查询用户列表。",
        DocumentProcessor.summaryOf("查询用户列表。支持按名称、编码过滤，返回分页结果。"));
  }

  @Test
  void summaryShouldUseFirstEnglishSentence() {
    assertEquals("List users.", DocumentProcessor.summaryOf("List users. Supports paging."));
  }

  @Test
  void summaryShouldFallBackToFullTextWithoutStop() {
    assertEquals("查询用户列表", DocumentProcessor.summaryOf("查询用户列表"));
  }

  @Test
  void summaryShouldNotBreakDecimalPoint() {
    assertEquals("适用于 v1.2 版本。", DocumentProcessor.summaryOf("适用于 v1.2 版本。后续内容"));
  }

  @Test
  void summaryShouldTruncateLongText() {
    String longText = "很长的说明".repeat(30);
    String summary = DocumentProcessor.summaryOf(longText);
    assertEquals(81, summary.length());
    assertTrue(summary.endsWith("…"));
  }
}
