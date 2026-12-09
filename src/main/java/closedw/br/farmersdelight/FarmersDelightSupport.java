package closedw.br.farmersdelight;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/**
 * Farmer's Delight兼容（原版）。
 * 厨锅通过反射访问 getInventory() 返回的 ItemStackHandler。
 * <p>
 * 类与方法只在类初始化时解析一次：这些名字在同一个 mod 版本线内不会变，
 * 而 {@code Class.forName} 与 {@code Method#getMethod}（每次都会复制一份 Method）
 * 放进按槽位调用的热路径里纯属白费——厨锅取"全部"一次就要读 9 个槽位。
 */
public final class FarmersDelightSupport {

    private FarmersDelightSupport() {
    }

    public static final String MOD_ID = "farmersdelight";

    private static final String COOKING_POT_CLASS = "vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity";

    private static final boolean LOADED = ModList.get().isLoaded(MOD_ID);

    /** 厨锅方块实体类；未安装或类不存在时为 null（后续调用直接短路）。 */
    private static final Class<?> COOKING_POT = LOADED ? resolve(COOKING_POT_CLASS) : null;
    private static final Method GET_INVENTORY = method(COOKING_POT, "getInventory");
    /** getInventory() 的返回类型（ItemStackHandler）：槽位读写方法都在它上面解析一次即可。 */
    private static final Class<?> HANDLER = GET_INVENTORY == null ? null : GET_INVENTORY.getReturnType();
    private static final Method GET_STACK = method(HANDLER, "getStackInSlot", int.class);
    private static final Method SET_STACK = method(HANDLER, "setStackInSlot", int.class, ItemStack.class);
    private static final Method INSERT_ITEM = method(HANDLER, "insertItem", int.class, ItemStack.class, boolean.class);

    private static Class<?> resolve(String className) {
        try {
            return Class.forName(className);
        }
        catch (Throwable t) {
            // 一次性解析：解析不了就当作"这个联动不可用"，不在热路径上反复重试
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
        return COOKING_POT != null;
    }

    public static boolean isCookingPot(BlockEntity blockEntity) {
        return COOKING_POT != null && COOKING_POT.isInstance(blockEntity);
    }

    public static ItemStack getSlot(BlockEntity blockEntity, int slot) {
        if (GET_INVENTORY == null || GET_STACK == null || !isCookingPot(blockEntity)) {
            return null;
        }
        try {
            Object inventory = GET_INVENTORY.invoke(blockEntity);
            if (inventory == null) {
                return null;
            }
            ItemStack stack = (ItemStack) GET_STACK.invoke(inventory, slot);
            if (stack == null || stack.isEmpty()) {
                return null;
            }
            return stack.copy();
        }
        catch (Throwable t) {
            // 目标模组自己的实现可能抛异常：这次读不到就当空槽
            return null;
        }
    }

    public static void removeFromSlot(BlockEntity blockEntity, int slot, int count) {
        if (GET_INVENTORY == null || GET_STACK == null || SET_STACK == null || count <= 0 || !isCookingPot(blockEntity)) {
            return;
        }
        try {
            Object inventory = GET_INVENTORY.invoke(blockEntity);
            if (inventory == null) {
                return;
            }
            ItemStack stack = (ItemStack) GET_STACK.invoke(inventory, slot);
            if (stack == null || stack.isEmpty()) {
                return;
            }
            if (count >= stack.getCount()) {
                SET_STACK.invoke(inventory, slot, ItemStack.EMPTY);
            }
            else {
                stack.shrink(count);
                SET_STACK.invoke(inventory, slot, stack);
            }
        }
        catch (Throwable t) {
            // 同上：拿不到就让调用方按"没取到"处理
        }
    }

    /**
     * 向厨锅指定槽位放入物品（ItemStackHandler#insertItem，自动同类堆叠合并）。
     * @param simulate true时只模拟不修改
     * @return 实际放入的数量；0表示没有放入
     */
    public static int insertToSlot(BlockEntity blockEntity, int slot, ItemStack stack, boolean simulate) {
        if (GET_INVENTORY == null || INSERT_ITEM == null || stack == null || stack.isEmpty() || !isCookingPot(blockEntity)) {
            return 0;
        }
        try {
            Object inventory = GET_INVENTORY.invoke(blockEntity);
            if (inventory == null) {
                return 0;
            }
            // 必须传副本：ItemStackHandler空槽插入时会把传入的堆叠实例直接存进槽位
            ItemStack probe = stack.copy();
            ItemStack remainder = (ItemStack) INSERT_ITEM.invoke(inventory, slot, probe, simulate);
            int leftover = (remainder == null || remainder.isEmpty()) ? 0 : remainder.getCount();
            return Math.max(0, stack.getCount() - leftover);
        }
        catch (Throwable t) {
            return 0;
        }
    }
}
