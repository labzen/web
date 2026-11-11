package cn.labzen.web.doc.spring;

import cn.labzen.web.api.response.result.FileResult;
import cn.labzen.web.doc.MergePolicy;
import cn.labzen.web.doc.MetadataRepository;
import cn.labzen.web.doc.MismatchPolicyResolver;
import cn.labzen.web.doc.StructureFingerprint;
import cn.labzen.web.doc.WebDocMerger;
import cn.labzen.web.doc.metadata.DocMetadata;
import cn.labzen.web.doc.metadata.OperationDoc;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import jakarta.annotation.Nonnull;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.Ordered;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;

/**
 * 单接口文档定制器。
 * <p>
 * 在 SpringDoc 反射出 {@link Operation} 后、最终渲染前执行（{@code Ordered} 取较低优先级，确保最后执行、不覆盖
 * 用户 {@code @Operation} 显式注解）：从 {@link HandlerMethod#getBeanType()} 定位 Controller 元数据，
 * 经 {@link StructureFingerprint} 比对结构指纹并按 {@code mismatch-policy} 裁决实际合并策略，
 * 再由 {@link WebDocMerger} 补齐接口描述、{@code operationId} 与请求参数描述。
 */
public class LabzenOperationCustomizer implements OperationCustomizer, Ordered {

  private final MetadataRepository repository;
  private final WebDocMerger merger;
  private final WebDocProperties configuration;
  private final MismatchPolicyResolver mismatchResolver;

  public LabzenOperationCustomizer(MetadataRepository repository, WebDocMerger merger,
                                  WebDocProperties configuration, MismatchPolicyResolver mismatchResolver) {
    this.repository = repository;
    this.merger = merger;
    this.configuration = configuration;
    this.mismatchResolver = mismatchResolver;
  }

  @Override
  public Operation customize(@Nonnull Operation operation, @Nonnull HandlerMethod handlerMethod) {
    DocMetadata meta = repository.getMetadata(handlerMethod.getBeanType());
    if (meta == null) {
      return operation;
    }
    boolean matched = StructureFingerprint.matches(meta, handlerMethod.getBeanType());
    MergePolicy effective = mismatchResolver.resolve(matched, configuration.getMismatchPolicy(),
        configuration.getMergePolicy());
    if (effective == MergePolicy.REFLECTION_ONLY) {
      return operation;
    }
    OperationDoc opDoc = repository.findOperation(handlerMethod);
    if (opDoc == null) {
      return operation;
    }
    Operation merged = merger.mergeOperation(operation, opDoc, effective);
    applyFileResultIfNeeded(merged, handlerMethod, opDoc);
    return merged;
  }

  /**
   * 当接口以 {@code FileResult} 作为响应（声明返回类型或可解析元数据指向 {@code FileResult}）时，
   * 将其 200 响应内容标记为二进制流，确保文档口径与文件下载一致。
   */
  private void applyFileResultIfNeeded(Operation operation, HandlerMethod handlerMethod, OperationDoc opDoc) {
    if (!isFileResult(handlerMethod, opDoc)) {
      return;
    }
    ApiResponses responses = operation.getResponses();
    if (responses == null) {
      responses = new ApiResponses();
      operation.setResponses(responses);
    }
    ApiResponse response = responses.get("200");
    if (response == null) {
      response = new ApiResponse();
      responses.putIfAbsent("200", response);
    }
    Content content = response.getContent();
    if (content == null) {
      content = new Content();
      response.setContent(content);
    }
    content.putIfAbsent("application/octet-stream",
        new MediaType().schema(new Schema().type("string").format("binary")));
  }

  private boolean isFileResult(HandlerMethod handlerMethod, OperationDoc opDoc) {
    Method method = handlerMethod.getMethod();
    if (method != null && FileResult.class.isAssignableFrom(method.getReturnType())) {
      return true;
    }
    return opDoc != null && opDoc.getReturnType() != null && opDoc.getReturnType().contains("FileResult");
  }

  @Override
  public int getOrder() {
    // 最后执行：仅次于最低优先级，确保用户 @Operation 显式注解优先
    return Ordered.LOWEST_PRECEDENCE - 10;
  }
}
