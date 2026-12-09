package closedw.br.container.rule;

import closedw.br.slot.SlotRole;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 一条槽位声明规则：把「某个方块的每个槽位是什么角色」写成数据。
 * 刻意不依赖任何 Minecraft 类型，方便离线验证解析结果。由 {@link SlotRuleParser} 从
 * JSON 文件或 Configured 字符串解析得到，由 {@link SlotRuleRegistry} 统一登记与自检。
 * {@code match} 的语法：逗号分隔多个匹配串，命中任意一个即匹配（忽略大小写）。
 */
public final class SlotRule {

    /**
     * 一次角色赋值。{@code slots} 为 null 表示「该容器的全部槽位」；
     * {@code role} 为 null 表示「任意角色」——该槽位同时算输入、燃料与输出。
     * 顺序有意义：同一个槽位被多次声明时，后面的覆盖前面的
     * （便于写「全部输出，但 5 号槽忽略」＝ {@code output="*"} 后再 {@code ignore=[5]}）。
     */
    public record Assignment(SlotRole role, List<Integer> slots) {

        /** 该赋值是否表示「任意角色」。 */
        public boolean anyRole() {
            return this.role == null;
        }
    }

    /**
     * 一个方向的槽位声明：保留赋值顺序，按容器尺寸延迟求值。
     */
    public record DeclaredSlots(List<Assignment> assignments) {

        public static final DeclaredSlots EMPTY = new DeclaredSlots(List.of());

        public boolean isEmpty() {
            return this.assignments.isEmpty();
        }

        /**
         * 逐槽解算声明：后写的赋值覆盖先写的，越界槽位号忽略。
         * <p>
         * 「任意角色」的赋值单独记在 {@code any} 里：它不落进单一角色表，
         * 查询时对输入/燃料/输出三种集合都算数（箱子、木桶这类没有槽位区分的容器用它）。
         */
        private Resolved resolve(int size) {
            int length = Math.max(0, size);
            SlotRole[] roles = new SlotRole[length];
            boolean[] any = new boolean[length];
            for (Assignment assignment : this.assignments) {
                if (assignment.slots() == null) {
                    for (int slot = 0; slot < length; slot++) {
                        roles[slot] = assignment.role();
                        any[slot] = assignment.anyRole();
                    }
                    continue;
                }
                for (int slot : assignment.slots()) {
                    if (slot >= 0 && slot < length) {
                        roles[slot] = assignment.role();
                        any[slot] = assignment.anyRole();
                    }
                }
            }
            return new Resolved(roles, any);
        }

        /**
         * 每个槽位的角色名（只用于日志）：未声明为 {@code NONE}，「任意角色」为 {@code INPUT|OUTPUT}。
         */
        public String[] roleNames(int size) {
            Resolved resolved = resolve(size);
            String[] names = new String[resolved.roles().length];
            for (int slot = 0; slot < names.length; slot++) {
                if (resolved.any()[slot]) {
                    names[slot] = "INPUT|OUTPUT";
                }
                else {
                    names[slot] = resolved.roles()[slot] == null
                            ? SlotRole.NONE.name()
                            : resolved.roles()[slot].name();
                }
            }
            return names;
        }

        /**
         * 该方向下属于某个槽位集合的槽位号：「任意角色」的槽位对任何集合都算数。
         * @return 有序去重的槽位号
         */
        public int[] indicesFor(int size, Set<SlotRole> wanted) {
            Resolved resolved = resolve(size);
            LinkedHashSet<Integer> result = new LinkedHashSet<>();
            for (int slot = 0; slot < resolved.roles().length; slot++) {
                boolean member = resolved.any()[slot]
                        || (resolved.roles()[slot] != null && wanted.contains(resolved.roles()[slot]));
                if (member) {
                    result.add(slot);
                }
            }
            int[] slots = new int[result.size()];
            int cursor = 0;
            for (int slot : result) {
                slots[cursor++] = slot;
            }
            return slots;
        }

        /** 解算结果：角色表 + 哪些槽位是「任意角色」。 */
        private record Resolved(SlotRole[] roles, boolean[] any) {
        }
    }

    private final String match;
    private final MatchPattern pattern;
    private final String configKey;
    private final String group;
    private final boolean defaultEnabled;
    private final int declaredSize;
    private final boolean sided;
    private final DeclaredSlots extract;
    private final DeclaredSlots deposit;

    public SlotRule(String match, String configKey, String group, boolean defaultEnabled, int declaredSize, boolean sided,
            DeclaredSlots extract, DeclaredSlots deposit) {
        this.match = match;
        // 匹配串在这里预编译一次：查询路径上只做字符串比较，不再 split/小写化
        this.pattern = MatchPattern.parse(match);
        this.configKey = configKey;
        this.group = group;
        this.defaultEnabled = defaultEnabled;
        this.declaredSize = declaredSize;
        this.sided = sided;
        this.extract = extract == null ? DeclaredSlots.EMPTY : extract;
        this.deposit = deposit == null ? DeclaredSlots.EMPTY : deposit;
    }

    /** 规则匹配串（可能含逗号分隔的多个匹配项）。 */
    public String match() {
        return this.match;
    }

    /** 预编译后的匹配串；查询时用它代替 {@link #match()} 的逐个解析。 */
    public MatchPattern pattern() {
        return this.pattern;
    }

    /** 该规则对应的 Configured 配置键；为 null 表示这条规则没有独立开关。 */
    public String configKey() {
        return this.configKey;
    }

    /**
     * 该规则在 Configured「容器开关」里所属的分组名；为 null 表示由规则的命名空间推断。
     * 分组名同时用作 {@code config.betterremoval.category.<分组>} 的翻译键。
     */
    public String group() {
        return this.group;
    }

    /** 配置键的默认值（仅在 {@link #configKey()} 不为 null 时有意义）。 */
    public boolean defaultEnabled() {
        return this.defaultEnabled;
    }

    /** 规则声明的槽位总数；0 表示未声明（跳过越界自检）。 */
    public int declaredSize() {
        return this.declaredSize;
    }

    /** 取出时是否要额外经过 canTakeItemThroughFace 校验。 */
    public boolean sided() {
        return this.sided;
    }

    /** 「取出」方向的槽位声明。 */
    public DeclaredSlots extract() {
        return this.extract;
    }

    /** 「放入」方向的槽位声明。 */
    public DeclaredSlots deposit() {
        return this.deposit;
    }

    public boolean isEmpty() {
        return this.match == null || this.match.isBlank();
    }

    /** 本规则声明过的最大槽位号 +1（两个方向取大者）；用于启动自检。 */
    public int highestSlot() {
        int highest = -1;
        for (DeclaredSlots declared : List.of(this.extract, this.deposit)) {
            for (Assignment assignment : declared.assignments()) {
                if (assignment.slots() == null) {
                    continue;
                }
                for (int slot : assignment.slots()) {
                    highest = Math.max(highest, slot);
                }
            }
        }
        return highest + 1;
    }

    /** 本规则声明过的全部槽位号（去重、仅用于自检告警）。 */
    public List<Integer> declaredSlots() {
        List<Integer> slots = new ArrayList<>();
        for (DeclaredSlots declared : List.of(this.extract, this.deposit)) {
            for (Assignment assignment : declared.assignments()) {
                if (assignment.slots() == null) {
                    continue;
                }
                for (int slot : assignment.slots()) {
                    if (!slots.contains(slot)) {
                        slots.add(slot);
                    }
                }
            }
        }
        return slots;
    }

    /** 本规则是否用了 {@code *}（全部槽位）声明。 */
    public boolean wildcard() {
        for (DeclaredSlots declared : List.of(this.extract, this.deposit)) {
            for (Assignment assignment : declared.assignments()) {
                if (assignment.slots() == null) {
                    return true;
                }
            }
        }
        return false;
    }
}
