package dev.villagestates;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

/**
 * Связь с TaCZ через рефлексию: мод собирается и работает и без него.
 * Имена методов сверены с веткой 1.21.1 репозитория TaCZ.
 */
public final class Guns {
    private static final Logger LOG = LoggerFactory.getLogger("villagestates/tacz");
    private static boolean broken = false;

    public static boolean available() {
        return !broken && ModList.get().isLoaded("tacz");
    }

    public static boolean isGun(ItemStack stack) {
        return !stack.isEmpty()
                && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("tacz");
    }

    /** Заряженное ружьё или пустой стак, если TaCZ недоступен. */
    public static ItemStack create(HolderLookup.Provider registries, String gunId) {
        if (!available()) return ItemStack.EMPTY;
        try {
            Class<?> type = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
            Object builder = type.getMethod("create").invoke(null);
            type.getMethod("setId", ResourceLocation.class)
                    .invoke(builder, ResourceLocation.fromNamespaceAndPath("tacz", gunId));
            type.getMethod("setAmmoCount", int.class).invoke(builder, 5);
            type.getMethod("setAmmoInBarrel", boolean.class).invoke(builder, true);
            Class<?> fireMode = Class.forName("com.tacz.guns.api.item.gun.FireMode");
            String wanted = gunId.equals("ak47") ? "AUTO" : "SEMI";
            for (Object mode : fireMode.getEnumConstants()) {
                if (((Enum<?>) mode).name().equals(wanted)) {
                    type.getMethod("setFireMode", fireMode).invoke(builder, mode);
                }
            }
            return (ItemStack) type.getMethod("build", HolderLookup.Provider.class).invoke(builder, registries);
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return ItemStack.EMPTY;
        }
    }

    public static void draw(LivingEntity shooter) {
        Supplier<ItemStack> held = shooter::getMainHandItem;
        call(shooter, "draw", new Class<?>[]{Supplier.class}, held);
    }

    public static void shoot(LivingEntity shooter, float pitch, float yaw) {
        Supplier<Float> p = () -> pitch;
        Supplier<Float> y = () -> yaw;
        Object result = call(shooter, "shoot", new Class<?>[]{Supplier.class, Supplier.class}, p, y);
        if (result == null) return;
        switch (result.toString()) {
            case "NEED_BOLT" -> call(shooter, "bolt", new Class<?>[0]);
            case "NO_AMMO" -> call(shooter, "reload", new Class<?>[0]);
            case "NOT_DRAW" -> draw(shooter);
            default -> {
            }
        }
    }

    private static Object call(LivingEntity shooter, String method, Class<?>[] types, Object... args) {
        if (!available()) return null;
        try {
            Class<?> api = Class.forName("com.tacz.guns.api.entity.IGunOperator");
            Object operator = api.getMethod("fromLivingEntity", LivingEntity.class).invoke(null, shooter);
            return api.getMethod(method, types).invoke(operator, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return null;
        }
    }

    private static void fail(Exception e) {
        broken = true;
        LOG.error("TaCZ отключён: не удалось обратиться к его API", e);
    }
}
