package cn.labzen.web.apt;

import cn.labzen.web.api.paging.Pageable;
import cn.labzen.web.apt.service.MenuDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * T0.2 门禁验证：类型可达闭包原型 + JSON 体积分片 + Jackson 可解析性。
 * <p>
 * 覆盖泛型、继承、枚举、循环引用、框架内置类型；演示单分片小于 60KB 的分片与重组，并被 Jackson 解析。
 */
public class TypeClosureProbeTest {

  private final ObjectMapper mapper = new ObjectMapper();

  // 自引用 + 枚举 + java.time + 泛型集合的样例 DTO
  static class SampleDto {
    enum Status { ACTIVE, DISABLED }

    Status status;
    java.time.LocalDateTime createdAt;
    List<SampleDto> children;
    Map<String, Integer> tags;
    String name;
  }

  @Test
  public void closureIncludesGenericsInheritanceEnumCircularAndFrameworkTypes() {
    Set<Class<?>> menuClosure = collectClosure(MenuDto.class);
    Set<Class<?>> sampleClosure = collectClosure(SampleDto.class);

    System.out.println("MenuDto 闭包类型数: " + menuClosure.size());
    menuClosure.stream().map(Class::getName).sorted().forEach(n -> System.out.println("  - " + n));
    System.out.println("SampleDto 闭包类型数: " + sampleClosure.size());
    sampleClosure.stream().map(Class::getName).sorted().forEach(n -> System.out.println("  - " + n));

    // 泛型 / 继承 / 框架内置类型：MenuDto 实现 Pageable，含 List<MenuDto> 自引用
    Assertions.assertTrue(menuClosure.contains(MenuDto.class), "应包含自身");
    Assertions.assertTrue(menuClosure.contains(Pageable.class), "应包含实现的接口（泛型/继承）");
    Assertions.assertTrue(menuClosure.contains(List.class), "应包含框架集合类型");
    Assertions.assertTrue(menuClosure.contains(Long.class), "应包含字段类型 Long");
    // 循环引用不应导致无限递归（visited 去重）
    Assertions.assertTrue(menuClosure.size() < 200, "闭包应被 visited 收敛，不应失控");

    // 枚举 / java.time / 自引用
    Assertions.assertTrue(sampleClosure.contains(SampleDto.Status.class), "应包含枚举类型");
    Assertions.assertTrue(sampleClosure.contains(java.time.LocalDateTime.class), "应包含 java.time 类型");
  }

  @Test
  public void largeJsonShardsUnder60KbAndParsesByJackson() throws Exception {
    // 构造一个超过 60KB 的 JSON（模拟完整 schema 元数据）
    StringBuilder sb = new StringBuilder();
    sb.append("{\"items\":[");
    for (int i = 0; i < 130; i++) {
      if (i > 0) {
        sb.append(',');
      }
      sb.append("{\"name\":\"");
      for (int k = 0; k < 500; k++) {
        sb.append('x');
      }
      sb.append("\",\"value\":").append(i).append("}");
    }
    sb.append("]}");
    String json = sb.toString();

    byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
    Assertions.assertTrue(bytes.length > 60000, "构造的 JSON 应超过 60KB 以触发分片");

    // 按 59KB 上限分片
    int max = 59000;
    List<String> shards = new ArrayList<>();
    int idx = 0;
    while (idx < bytes.length) {
      int end = Math.min(bytes.length, idx + max);
      shards.add(new String(Arrays.copyOfRange(bytes, idx, end), StandardCharsets.UTF_8));
      idx = end;
    }

    Assertions.assertTrue(shards.size() >= 2, "应至少分 2 片");
    for (String shard : shards) {
      Assertions.assertTrue(shard.getBytes(StandardCharsets.UTF_8).length <= max, "单分片应小于 60KB");
    }

    String reassembled = String.join("", shards);
    Assertions.assertEquals(json, reassembled, "重组后应与原 JSON 一致");

    JsonNode node = mapper.readValue(reassembled, JsonNode.class);
    Assertions.assertTrue(node.has("items"), "重组 JSON 应可被 Jackson 解析");
    Assertions.assertEquals(130, node.get("items").size(), "数组元素数量应正确");

    System.out.println("JSON 总字节: " + bytes.length + ", 分片数: " + shards.size() + ", 单分片上限: " + max);
  }

  private Set<Class<?>> collectClosure(Class<?> root) {
    Set<Class<?>> visited = new HashSet<>();
    collect(root, visited);
    return visited;
  }

  private void collect(Class<?> type, Set<Class<?>> visited) {
    if (type == null || type.isPrimitive() || type == Object.class) {
      if (type != null && type.isPrimitive()) {
        visited.add(type);
      }
      return;
    }
    if (!visited.add(type)) {
      return;
    }
    if (!isLeaf(type)) {
      for (Field field : type.getDeclaredFields()) {
        collectType(field.getGenericType(), visited);
      }
    }
    if (type.getSuperclass() != null) {
      collect(type.getSuperclass(), visited);
    }
    for (Class<?> iface : type.getInterfaces()) {
      collect(iface, visited);
    }
  }

  private boolean isLeaf(Class<?> type) {
    if (type.isEnum() || type == String.class) {
      return true;
    }
    Package pkg = type.getPackage();
    if (pkg != null) {
      String name = pkg.getName();
      if (name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.")) {
        return true;
      }
    }
    return false;
  }

  private void collectType(Type type, Set<Class<?>> visited) {
    if (type instanceof Class<?> c) {
      collect(c, visited);
    } else if (type instanceof ParameterizedType pt) {
      collect((Class<?>) pt.getRawType(), visited);
      for (Type arg : pt.getActualTypeArguments()) {
        collectType(arg, visited);
      }
    } else if (type instanceof GenericArrayType g) {
      collectType(g.getGenericComponentType(), visited);
    } else if (type instanceof WildcardType w) {
      for (Type b : w.getUpperBounds()) {
        collectType(b, visited);
      }
    } else if (type instanceof TypeVariable tv) {
      for (Type b : tv.getBounds()) {
        collectType(b, visited);
      }
    }
  }
}
