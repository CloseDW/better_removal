package closedw.br.cookingforblockheads;

import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Cooking for Blockheads烤炉的兼容。
 * 使用反射访问，try/catch。
 * 烤炉槽位布局（OvenBlockEntity 内部容器，共20格）：
 *   0-2   输入槽
 *   3     燃料槽
 *   4-6   输出槽
 *   7-15  3x3加工格
 *   16-19 工具槽
 * 烤炉方块实体本身不是Container，反射拿内部容器后复用通用读写。
 * <p>
 * 类与方法只在类初始化时解析一次（同 {@code FarmersDelightSupport} 的理由）。
 * 配置项字段名仍然是"读到的 Data 类上"解析——那个类不写死在代码里，
 * 所以按类缓存一次（{@link ClassValue}），而不是每次调用 {@code getField} 走一遍继承链。
 */
public final class CookingForBlockheadsSupport {

    private CookingForBlockheadsSupport() {
    }

    public static final String MOD_ID = "cookingforblockheads";

    private static final String OVEN_CLASS = "net.blay09.mods.cookingforblockheads.block.entity.OvenBlockEntity";

    private static final String CONFIG_CLASS = "net.blay09.mods.cookingforblockheads.CookingForBlockheadsConfig";

    /** 配置里"禁止烤炉自动化"的字段名。 */
    private static final String AUTOMATION_FIELD = "disallowOvenAutomation";

    private static final boolean LOADED = ModList.get().isLoaded(MOD_ID);

    private static final Class<?> OVEN = LOADED ? resolve(OVEN_CLASS) : null;
    private static final Method GET_INTERNAL_CONTAINER = method(OVEN, "getInternalContainer");

    private static final Class<?> CONFIG = LOADED ? resolve(CONFIG_CLASS) : null;
    private static final Method GET_ACTIVE = method(CONFIG, "getActive");

    /** 配置数据类 → 「禁止自动化」字段；取不到时缓存 null。 */
    private static final ClassValue<Field> AUTOMATION_FIELDS = new ClassValue<>() {
        @Override
        protected Field computeValue(Class<?> type) {
            try {
                return type.getField(AUTOMATION_FIELD);
            }
            catch (Throwable t) {
                return null;
            }
        }
    };

    private static Class<?> resolve(String className) {
        try {
            return Class.forName(className);
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) {
        if (owner == null) {
            return null;
        }
        try {
            return owner.getMethod(name, parameters);
        }
        catch (Throwable t) {
            return null;
        }
    }

    public static boolean isLoaded() {
        return OVEN != null;
    }

    /** 判断给定方块是否为烤炉（含全部染色变体，按方块实体类型判断）。 */
    public static boolean isOven(BlockEntity blockEntity) {
        return OVEN != null && OVEN.isInstance(blockEntity);
    }

    /**
     * CFB配置中的“禁止烤炉自动化”（disallowOvenAutomation）是否开启。
     * 开启时本模组对烤炉不动作。读不到配置时按未开启处理。
     */
    public static boolean isAutomationDisallowed() {
        if (GET_ACTIVE == null) {
            return false;
        }
        try {
            Object data = GET_ACTIVE.invoke(null);
            if (data == null) {
                return false;
            }
            Field field = AUTOMATION_FIELDS.get(data.getClass());
            return field != null && field.getBoolean(data);
        }
        catch (Throwable t) {
            return false;
        }
    }

    /**
     * 获取烤炉的内部容器。返回null表示不可用。
     * 注意：开关由调用方通过 isAutomationDisallowed() 检查。
     */
    public static Container getInternalContainer(BlockEntity blockEntity) {
        if (GET_INTERNAL_CONTAINER == null || !isOven(blockEntity)) {
            return null;
        }
        try {
            Object container = GET_INTERNAL_CONTAINER.invoke(blockEntity);
            return container instanceof Container c ? c : null;
        }
        catch (Throwable t) {
            return null;
        }
    }
}
