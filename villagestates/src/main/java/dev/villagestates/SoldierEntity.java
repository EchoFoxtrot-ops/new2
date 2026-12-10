package dev.villagestates;

import dev.villagestates.sim.PlayerRecord;
import dev.villagestates.sim.Settlement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.UUID;

/** Солдат: гарнизон поселения или боец в армии игрока. */
public class SoldierEntity extends PathfinderMob {
    public enum Order { GUARD, FOLLOW, HOLD, MOVE }

    private String realm = "";
    /** Поселение гарнизона, пусто у бойцов игрока. */
    private String home = "";
    @Nullable
    private UUID owner;
    private Order order = Order.GUARD;
    @Nullable
    private BlockPos post;
    private boolean drawn = false;

    public SoldierEntity(EntityType<? extends SoldierEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 24)
                .add(Attributes.ATTACK_DAMAGE, 3)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OrderGoal());
        goalSelector.addGoal(2, new ShootGoal());
        goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.1, true) {
            @Override
            public boolean canUse() {
                return !isRanged() && super.canUse();
            }
        });
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override
            public boolean canUse() {
                return order == Order.GUARD && super.canUse();
            }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));

        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(
                this, LivingEntity.class, 10, true, false, this::isEnemy));
    }

    public void enlist(String realm, String home, @Nullable UUID owner, BlockPos post) {
        this.realm = realm;
        this.home = home;
        this.owner = owner;
        this.order = owner == null ? Order.GUARD : Order.FOLLOW;
        this.post = post;
        if (owner == null) restrictTo(post, 24);
    }

    public void command(Order order, @Nullable BlockPos post) {
        this.order = order;
        this.post = post;
        setTarget(null);
        getNavigation().stop();
    }

    public String realm() {
        return realm;
    }

    public String home() {
        return home;
    }

    public boolean ownedBy(UUID id) {
        return id.equals(owner);
    }

    public boolean isGarrison() {
        return owner == null;
    }

    @Nullable
    private StateData data() {
        MinecraftServer server = getServer();
        return server == null ? null : StateData.get(server);
    }

    private boolean isFriend(LivingEntity other) {
        if (other instanceof SoldierEntity s) return s.realm.equals(realm);
        if (other instanceof Player p) {
            if (p.getUUID().equals(owner)) return true;
            StateData data = data();
            if (data == null) return false;
            PlayerRecord record = data.world.players.get(p.getUUID().toString());
            return record != null && record.realm.equals(realm);
        }
        return false;
    }

    private boolean isEnemy(LivingEntity other) {
        if (other instanceof Monster) return true;
        StateData data = data();
        if (data == null) return false;
        if (other instanceof SoldierEntity s) return data.world.atWar(realm, s.realm);
        if (other instanceof Player p && !p.isCreative() && !p.isSpectator()) {
            PlayerRecord record = data.world.players.get(p.getUUID().toString());
            return record != null && data.world.atWar(realm, record.realm);
        }
        return false;
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !isFriend(target) && super.canAttack(target);
    }

    private boolean isRanged() {
        ItemStack held = getMainHandItem();
        return held.getItem() instanceof BowItem || Guns.isGun(held);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) return;
        if (!drawn && Guns.isGun(getMainHandItem())) {
            Guns.draw(this);
            drawn = true;
        }
        if (tickCount % 40 == 0 && !home.isEmpty()) {
            StateData data = data();
            if (data != null) {
                Settlement s = data.world.byName(home);
                if (s != null && !s.realm.equals(realm)) {
                    realm = s.realm;
                    Army.equip(this, data, s);
                    setTarget(null);
                }
            }
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        StateData data = data();
        if (data == null) return;
        Settlement s = home.isEmpty() ? null : data.world.byName(home);
        if (s != null) s.population = Math.max(4, s.population - 1);
        if (source.getEntity() instanceof ServerPlayer player) {
            PlayerRecord record = data.player(player.getUUID());
            if (record.quest == PlayerRecord.Quest.KILL && record.target.equals(realm)) record.progress++;
        }
        data.setDirty();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("realm", realm);
        tag.putString("home", home);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putString("order", order.name());
        if (post != null) tag.putLong("post", post.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        realm = tag.getString("realm");
        home = tag.getString("home");
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        if (tag.contains("order")) order = Order.valueOf(tag.getString("order"));
        post = tag.contains("post") ? BlockPos.of(tag.getLong("post")) : null;
        if (owner == null && post != null) restrictTo(post, 24);
    }

    /** Приказы игрока: идти за ним, держать позицию, наступать. */
    private class OrderGoal extends Goal {
        OrderGoal() {
            setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (owner == null) return false;
            boolean fighting = getTarget() != null && getTarget().isAlive();
            if (order == Order.FOLLOW) {
                Player p = level().getPlayerByUUID(owner);
                return p != null && distanceToSqr(p) > (fighting ? 24 * 24 : 5 * 5);
            }
            if (post == null) return false;
            double limit = order == Order.MOVE ? 4 : 2;
            return !fighting && blockPosition().distSqr(post) > limit * limit;
        }

        @Override
        public void tick() {
            if (tickCount % 5 != 0 && !getNavigation().isDone()) return;
            if (order == Order.FOLLOW && owner != null) {
                Player p = level().getPlayerByUUID(owner);
                if (p == null) return;
                if (distanceToSqr(p) > 32 * 32 && p.onGround()) {
                    teleportTo(p.getX(), p.getY(), p.getZ());
                } else {
                    getNavigation().moveTo(p, 1.2);
                }
            } else if (post != null) {
                getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 1.1);
            }
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }
    }

    /** Стрельба из ружья TaCZ или из лука. */
    private class ShootGoal extends Goal {
        private int cooldown = 20;

        ShootGoal() {
            setFlags(EnumSet.of(Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return isRanged() && getTarget() != null && getTarget().isAlive();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target == null) return;
            boolean visible = getSensing().hasLineOfSight(target);
            double distance = distanceTo(target);
            if (order == Order.GUARD || order == Order.MOVE) {
                if (!visible || distance > 24) getNavigation().moveTo(target, 1.0);
                else getNavigation().stop();
            }
            getLookControl().setLookAt(target, 30, 30);
            if (--cooldown > 0 || !visible || distance > 40) return;

            double dx = target.getX() - getX();
            double dy = target.getEyeY() - 0.3 - getEyeY();
            double dz = target.getZ() - getZ();
            double flat = Math.sqrt(dx * dx + dz * dz);
            float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
            float pitch = (float) -(Mth.atan2(dy, flat) * Mth.RAD_TO_DEG);
            setYRot(yaw);
            setYHeadRot(yaw);
            setYBodyRot(yaw);
            setXRot(pitch);

            if (Guns.isGun(getMainHandItem())) {
                float spreadPitch = (random.nextFloat() - 0.5f) * 4;
                float spreadYaw = (random.nextFloat() - 0.5f) * 4;
                Guns.shoot(SoldierEntity.this, pitch + spreadPitch, yaw + spreadYaw);
                cooldown = 20 + random.nextInt(10);
            } else {
                Arrow arrow = new Arrow(level(), SoldierEntity.this, new ItemStack(Items.ARROW), getMainHandItem());
                arrow.shoot(dx, dy + flat * 0.2, dz, 1.6f, 7);
                arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
                level().addFreshEntity(arrow);
                playSound(SoundEvents.ARROW_SHOOT, 1, 1);
                cooldown = 35 + random.nextInt(10);
            }
        }
    }
}
