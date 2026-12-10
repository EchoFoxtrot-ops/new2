package dev.villagestates;

import dev.villagestates.client.ClientSetup;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(VillageStates.MOD_ID)
public final class VillageStates {
    public static final String MOD_ID = "villagestates";

    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<SoldierEntity>> SOLDIER =
            ENTITIES.register("soldier", () -> EntityType.Builder
                    .<SoldierEntity>of(SoldierEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .build("soldier"));

    public VillageStates(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) ->
                event.put(SOLDIER.get(), SoldierEntity.createAttributes().build()));
        modBus.addListener(Net::register);
        if (FMLEnvironment.dist == Dist.CLIENT) ClientSetup.register(modBus);
    }
}
