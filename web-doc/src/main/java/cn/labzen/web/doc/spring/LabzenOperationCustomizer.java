package cn.labzen.web.doc.spring;

import cn.labzen.web.api.response.result.FileResult;
import cn.labzen.web.api.response.result.Result;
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
 * 再由 {@link WebDocMerger} 补齐接口描述、{@code operationId} 与请求参数描述；元数据缺失时该步跳过，
 * 仅按反射结果呈现。
 * <p>
 * 对返回 {@code Result}（labzen 标准响应信封接口，非 {@code FileResult}）的接口，额外合成信封 schema：
 * 以 {@code code / message / value} 描述标准结构，使文档呈现与运行时 JSON 一致。其中 {@code value} 为业务数据，
 * 因 {@code Result} 是非泛型接口（{@code value()} 返回 {@code Object}），静态层面无法恢复具体业务类型，故记作
 * 任意对象（运行时为实际业务对象）。文件下载（{@code FileResult}）则交由二进制流处理，不套用 JSON 信封。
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
    OperationDoc opDoc = repository.findOperation(handlerMethod);
    Operation result = mergeMetadata(operation, handlerMethod, opDoc);
    applyResultEnvelopeIfNeeded(result, handlerMethod);
    applyFileResultIfNeeded(result, handlerMethod, opDoc);
    return result;
  }

  /**
   * 按 APT 元数据补齐接口描述、{@code operationId} 与参数描述；元数据缺失或合并策略为
   * {@link MergePolicy#REFLECTION_ONLY} 时原样返回，仅按反射结果呈现。
   */
  private Operation mergeMetadata(Operation operation, HandlerMethod handlerMethod, OperationDoc opDoc) {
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
    return opDoc == null ? operation : merger.mergeOperation(operation, opDoc, effective);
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

  /**
   * 当接口声明返回 {@code Result}（标准响应信封接口，非 {@code FileResult}）时，将其 200 响应的 JSON schema
   * 替换为信封结构（{@code code / message / value}），使文档呈现与运行时 JSON 一致。
   */
  private void applyResultEnvelopeIfNeeded(Operation operation, HandlerMethod handlerMethod) {
    Method method = handlerMethod.getMethod();
    if (method == null) {
      return;
    }
    Class<?> returnType = method.getReturnType();
    if (!Result.class.isAssignableFrom(returnType) || FileResult.class.isAssignableFrom(returnType)) {
      return;
    }
    ApiResponses responses = operation.getResponses();
    if (responses == null) {
      return;
    }
    ApiResponse response = responses.get("200");
    if (response == null) {
      return;
    }
    Content content = response.getContent();
    if (content == null || content.isEmpty()) {
      return;
    }
    Schema envelope = buildEnvelope();
    // 响应 content 的 media type key 不一定是 application/json（如 */*），对所有 media type 套用信封 schema
    content.forEach((mediaType, mediaTypeObj) -> mediaTypeObj.schema(envelope));
  }

  private static Schema buildEnvelope() {
    Schema envelope = new Schema().type("object")
        .description("标准响应信封：code 状态码 / message 消息 / value 业务数据");
    envelope.addProperty("code", new Schema().type("integer").format("int32").description("状态码"));
    envelope.addProperty("message", new Schema().type("string").description("响应消息"));
    envelope.addProperty("value", new Schema().type("object").description("业务数据（任意结构，运行时为实际业务对象）"));
    return envelope;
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
