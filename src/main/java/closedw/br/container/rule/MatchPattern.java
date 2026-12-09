package closedw.br.container.rule;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 一条「匹配串」的预编译形式。
 * <p>
 * 语法（忽略大小写，逗号分隔多个候选，命中任意一个即算匹配）：
 * {@code *} / 模组ID / {@code 模组ID:*} / {@code 模组ID:方块ID} / {@code @类名前缀}。
 * 规则与手动指认的映射共用这一套。
 * <p>
 * <b>为什么要预编译</b>：匹配发生在"每次右击容器"的路径上，一次交互里同一个方块会被反复询问
 * （是否能操作 / 开关是否被关 / 有没有这类槽位 / 要不要 sided 校验）。
 * 旧写法每次都 {@code split(",")}、每个候选 {@code toLowerCase()}，
 * 连"按类名兜底"那一支也要把类名小写化一遍——纯字符串分配，而且恰好是
 * <b>没命中任何规则时最贵</b>（箱子、木桶这类最常见的容器正好走这条路）。
 * <p>
 * 预编译之后：候选串在构造时拆好、小写化好；运行时只做字符串比较，
 * 类名兜底用 {@link String#regionMatches} 大小写无关比较，<b>零分配</b>。
 * <p>
 * 判定顺序是"方块 ID 优先、类名兜底"：先看方块 ID / 命名空间，都没中才去比类名前缀。
 * 两者是或的关系，所以顺序不影响结果，但把最常见的命中放在前面能省掉类名比较。
 */
public final class MatchPattern {

    /** 什么都不匹配（空串 / null）。 */
    public static final MatchPattern EMPTY = new MatchPattern("", new String[0], new String[0], new String[0], false);

    private final String raw;
    /** 形如 {@code mod:block} 的精确方块 ID（已小写）。 */
    private final String[] exactIds;
    /** 命名空间候选，来自 {@code mod} 或 {@code mod:*}（已小写）。 */
    private final String[] namespaces;
    /** 类名前缀，来自 {@code @完整类名}（已小写、已去掉前导 @）。 */
    private final String[] classPrefixes;
    /** 是否含 {@code *}（匹配一切）。 */
    private final boolean wildcard;

    private MatchPattern(String raw, String[] exactIds, String[] namespaces, String[] classPrefixes, boolean wildcard) {
        this.raw = raw;
        this.exactIds = exactIds;
        this.namespaces = namespaces;
        this.classPrefixes = classPrefixes;
        this.wildcard = wildcard;
    }

    /** 解析一条匹配串；null / 空白返回 {@link #EMPTY}。 */
    public static MatchPattern parse(String raw) {
        if (raw == null) {
            return EMPTY;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return EMPTY;
        }
        List<String> exactIds = new ArrayList<>(2);
        List<String> namespaces = new ArrayList<>(2);
        List<String> classPrefixes = new ArrayList<>(2);
        boolean wildcard = false;
        for (String part : trimmed.split(",")) {
            String entry = part.trim().toLowerCase(Locale.ROOT);
            if (entry.isEmpty()) {
                continue;
            }
            if (entry.equals("*")) {
                wildcard = true;
            }
            else if (entry.charAt(0) == '@') {
                classPrefixes.add(entry.substring(1));
            }
            else if (entry.endsWith(":*")) {
                namespaces.add(entry.substring(0, entry.length() - 2));
            }
            else if (entry.indexOf(':') >= 0) {
                exactIds.add(entry);
            }
            else {
                // 只有模组 ID：匹配该命名空间下的所有方块
                namespaces.add(entry);
            }
        }
        return new MatchPattern(trimmed,
                exactIds.toArray(new String[0]),
                namespaces.toArray(new String[0]),
                classPrefixes.toArray(new String[0]),
                wildcard);
    }

    /** 原始匹配串（日志与去重用）。 */
    public String raw() {
        return this.raw;
    }

    /**
     * 该方块实体是否命中本模式。
     * @param blockEntity 被查询的方块实体
     * @param blockId 它的方块 ID（调用方算一次就好）；取不到时传 null，
     *                此时只剩 {@code *} 与 {@code @类名} 两个候选还能命中，与旧语义一致
     */
    public boolean matches(BlockEntity blockEntity, ResourceLocation blockId) {
        if (blockEntity == null) {
            return false;
        }
        if (this.wildcard) {
            return true;
        }
        if (blockId != null) {
            String fullId = blockId.toString();
            for (String candidate : this.exactIds) {
                if (candidate.equals(fullId)) {
                    return true;
                }
            }
            if (this.namespaces.length > 0) {
                String namespace = blockId.getNamespace();
                for (String candidate : this.namespaces) {
                    if (candidate.equals(namespace)) {
                        return true;
                    }
                }
            }
        }
        if (this.classPrefixes.length == 0) {
            return false;
        }
        // 类名兜底：大小写无关的前缀比较，不产生任何字符串
        String className = blockEntity.getClass().getName();
        for (String prefix : this.classPrefixes) {
            if (className.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return true;
            }
        }
        return false;
    }
}
