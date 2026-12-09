package closedw.br.container.menu;

import closedw.br.BetterRemoval;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

import java.util.function.Supplier;

/**
 * 临时菜单的静音闸。
 * <p>
 * 本模组的临时菜单只用来读写槽位，但构造/关闭容器菜单会让容器自己走 {@code startOpen}/{@code stopOpen}；
 * 预览、指认自检与直接交互里它会反复构造，每次都出声就会连成一片。
 * <p>
 * 抑制只覆盖 {@link #silently} 的作用域，并且按<b>线程</b>隔离：服务端 tick 线程与客户端渲染线程各自建菜单，
 * 互不干扰，作用域之外的音效照常播放。
 */
@EventBusSubscriber(modid = BetterRemoval.MODID)
public final class MenuSounds {

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private MenuSounds() {
    }

    /** 在静音作用域里执行 action。 */
    public static <T> T silently(Supplier<T> action) {
        DEPTH.set(DEPTH.get() + 1);
        try {
            return action.get();
        }
        finally {
            DEPTH.set(DEPTH.get() - 1);
        }
    }

    /** 在静音作用域里执行 action。 */
    public static void silently(Runnable action) {
        DEPTH.set(DEPTH.get() + 1);
        try {
            action.run();
        }
        finally {
            DEPTH.set(DEPTH.get() - 1);
        }
    }

    @SubscribeEvent
    public static void onPlayLevelSound(PlayLevelSoundEvent event) {
        if (DEPTH.get() > 0) {
            event.setCanceled(true);
        }
    }
}
