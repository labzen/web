package cn.labzen.web.apt.internal.doc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Javadoc 清洗规则：开发者只需写标准注释，抽取结果即为可直接展示的纯文本。
 */
class JavadocExtractorTest {

  @Test
  void cleanShouldKeepGenericTextFromCodeTag() {
    assertEquals("返回 Result<String> 结果",
        JavadocExtractor.clean("返回 {@code Result<String>} 结果"));
  }

  @Test
  void cleanShouldResolveInlineLinkTags() {
    assertEquals("参见 用户 与 User",
        JavadocExtractor.clean("参见 {@link UserDto 用户} 与 {@link User}"));
  }

  @Test
  void cleanShouldDropHtmlMarkupAndBlockTags() {
    String raw = "分页查询资源列表。<p>支持 <b>关键字</b> 过滤</p>\n"
        + " * <ul><li>按名称</li><li>按编码</li></ul>\n"
        + " * @param keyword 查询关键字\n"
        + " * @return 分页结果";
    assertEquals("分页查询资源列表。 支持 关键字 过滤 · 按名称 · 按编码",
        JavadocExtractor.clean(raw));
  }

  @Test
  void cleanShouldDecodeHtmlEntities() {
    assertEquals("当 a < b 且 c > d 时成立",
        JavadocExtractor.clean("当 a &lt; b 且 c &gt; d 时成立"));
  }

  @Test
  void cleanShouldKeepPlainChineseUntouched() {
    assertEquals("查询租户列表。", JavadocExtractor.clean("  * 查询租户列表。\n"));
  }
}
