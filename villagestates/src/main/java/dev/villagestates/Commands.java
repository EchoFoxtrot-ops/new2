package dev.villagestates;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.villagestates.sim.Government;
import dev.villagestates.sim.PlayerRecord;
import dev.villagestates.sim.Settlement;
import dev.villagestates.sim.World;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

@EventBusSubscriber(modid = VillageStates.MOD_ID)
public final class Commands {
    private static final int EMERALDS_PER_SOLDIER = 3;

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(literal("vs")
                .then(literal("help").executes(Commands::help))
                .then(literal("list").executes(Commands::list))
                .then(literal("here").executes(Commands::here))
                .then(literal("map").executes(Commands::map))
                .then(literal("rank").executes(Commands::rank))
                .then(literal("join").executes(Commands::join))
                .then(literal("leave").executes(Commands::leave))
                .then(literal("create")
                        .then(argument("name", StringArgumentType.greedyString()).executes(Commands::create)))
                .then(literal("quest").executes(Commands::quest))
                .then(literal("recruit")
                        .then(argument("count", IntegerArgumentType.integer(1, 32)).executes(Commands::recruit)))
                .then(literal("order")
                        .then(literal("follow").executes(c -> order(c, SoldierEntity.Order.FOLLOW)))
                        .then(literal("hold").executes(c -> order(c, SoldierEntity.Order.HOLD)))
                        .then(literal("attack").executes(c -> order(c, SoldierEntity.Order.MOVE))))
                .then(literal("war")
                        .then(argument("name", StringArgumentType.greedyString()).executes(Commands::war)))
                .then(literal("peace")
                        .then(argument("name", StringArgumentType.greedyString()).executes(Commands::peace)))
                .then(literal("gov")
                        .then(literal("democracy").executes(c -> government(c, Government.DEMOCRACY)))
                        .then(literal("communism").executes(c -> government(c, Government.COMMUNISM)))
                        .then(literal("totalitarian").executes(c -> government(c, Government.TOTALITARIAN))))
                .then(literal("found").requires(s -> s.hasPermission(2))
                        .then(argument("name", StringArgumentType.greedyString()).executes(Commands::found)))
                .then(literal("skip").requires(s -> s.hasPermission(2))
                        .then(argument("days", IntegerArgumentType.integer(1, 100)).executes(Commands::skip)))
                .then(literal("rebel").requires(s -> s.hasPermission(2)).executes(Commands::rebel)));
    }

    private static int help(CommandContext<CommandSourceStack> ctx) {
        for (String line : new String[]{
                "Карта: клавиша N или /vs map",
                "/vs list, /vs here — сведения",
                "/vs join — вступить (стоя на территории), /vs leave — уйти",
                "/vs create <название> — основать своё государство",
                "/vs quest — взять задание, /vs rank — звание",
                "/vs recruit <число> — нанять (3 изумруда за бойца)",
                "/vs order follow|hold|attack — приказы армии",
                "Правителю: /vs war|peace <государство>, /vs gov democracy|communism|totalitarian"}) {
            reply(ctx, line);
        }
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        StateData data = data(ctx);
        reply(ctx, "День " + data.world.day + ", " + data.world.era().title
                + ". Поселений: " + data.world.settlements.size());
        for (Settlement s : data.world.settlements) {
            reply(ctx, "• " + s.name + " [" + s.culture.title + "] государство " + s.realm + ", "
                    + s.government.title + ", жителей " + s.population + ", x=" + s.x + " z=" + s.z);
        }
        return 1;
    }

    private static int here(CommandContext<CommandSourceStack> ctx) {
        StateData data = data(ctx);
        Settlement s = ownerHere(ctx, data);
        if (s == null) return fail(ctx, "Это ничейные земли.");
        reply(ctx, s.name + " (" + s.culture.title + "), государство " + s.realm + ", " + s.government.title);
        reply(ctx, "Жителей: " + s.population + ", войско: " + s.military(data.world.era()));
        reply(ctx, "Еда: " + (int) s.food + ", дерево: " + (int) s.wood + ", железо: " + (int) s.iron);
        reply(ctx, "Спокойствие: " + (int) s.stability + "/100, восстаний: " + s.rebellions);
        return 1;
    }

    private static int map(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Net.sendMap(ctx.getSource().getPlayerOrException());
        return 1;
    }

    private static int rank(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        PlayerRecord r = data.player(player.getUUID());
        reply(ctx, "Государство: " + (r.inRealm() ? r.realm : "нет") + ". Звание: " + r.rank()
                + ". Заслуги: " + r.merit);
        reply(ctx, "Бойцов рядом: " + Army.count(player) + " из " + r.armyLimit());
        if (r.quest == PlayerRecord.Quest.CAPTURE) {
            Settlement t = data.world.byName(r.target);
            reply(ctx, "Задание: захватить " + r.target + (t == null ? "" : " (x=" + t.x + " z=" + t.z + ")"));
        } else if (r.quest == PlayerRecord.Quest.KILL) {
            reply(ctx, "Задание: разбить солдат " + r.target + " " + r.progress + "/" + PlayerRecord.KILL_GOAL);
        }
        return 1;
    }

    private static int join(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        PlayerRecord r = data.player(player.getUUID());
        if (r.inRealm()) return fail(ctx, "Ты уже служишь: " + r.realm + ". Сначала /vs leave");
        Settlement s = ownerHere(ctx, data);
        if (s == null) return fail(ctx, "Встань на территорию того, к кому хочешь вступить.");
        r.realm = s.realm;
        data.setDirty();
        reply(ctx, "Ты вступил в государство " + s.realm + ". Бери задание: /vs quest");
        return 1;
    }

    private static int leave(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        data.player(player.getUUID()).leave();
        for (SoldierEntity soldier : Army.nearbyOwned(player, 128)) soldier.discard();
        data.setDirty();
        reply(ctx, "Ты теперь странник.");
        return 1;
    }

    private static int create(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        PlayerRecord r = data.player(player.getUUID());
        if (r.inRealm()) return fail(ctx, "Сначала выйди из государства: /vs leave");
        if (player.level().dimension() != Level.OVERWORLD) return fail(ctx, "Только в обычном мире.");
        Settlement s = settle(ctx, data);
        if (s == null) return 0;
        s.population = 12;
        s.food = 80;
        r.realm = s.name;
        r.ruler = true;
        data.world.protectedUntil.put(s.name, data.world.day + 7);
        Army.recruit(player, data, s, 4);
        data.setDirty();
        ServerEvents.broadcast(player.server, "Основано государство " + s.name + "!");
        return 1;
    }

    /** Новое поселение на месте игрока с названием из команды. */
    private static Settlement settle(CommandContext<CommandSourceStack> ctx, StateData data) {
        BlockPos pos = BlockPos.containing(ctx.getSource().getPosition());
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > 32 || name.contains(World.SEPARATOR)) {
            fail(ctx, "Название от 1 до 32 знаков.");
            return null;
        }
        if (data.world.byName(name) != null || data.world.realmSize(name) > 0) {
            fail(ctx, "Такое название уже занято.");
            return null;
        }
        if (data.world.near(pos.getX(), pos.getZ()) != null) {
            fail(ctx, "Слишком близко к другому поселению (нужно " + World.MIN_DISTANCE + " блоков).");
            return null;
        }
        Settlement s = data.world.found(ServerEvents.cultureAt(ctx.getSource().getLevel(), pos),
                pos.getX(), pos.getZ(), new Random());
        s.name = name;
        s.realm = name;
        return s;
    }

    private static int quest(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        PlayerRecord r = data.player(player.getUUID());
        if (!r.inRealm()) return fail(ctx, "Сначала вступи в государство или создай своё.");
        if (r.quest != PlayerRecord.Quest.NONE) return rank(ctx);
        Settlement target = data.world.nearestForeign(r.realm, player.getBlockX(), player.getBlockZ());
        if (target == null) return fail(ctx, "Чужих поселений пока не открыто. Найди ещё деревню.");
        List<String> news = new ArrayList<>();
        data.world.declareWar(r.realm, target.realm, news);
        news.forEach(line -> ServerEvents.broadcast(player.server, line));
        if (player.getRandom().nextBoolean()) {
            r.quest = PlayerRecord.Quest.CAPTURE;
            r.target = target.name;
        } else {
            r.quest = PlayerRecord.Quest.KILL;
            r.target = target.realm;
        }
        r.progress = 0;
        data.setDirty();
        return rank(ctx);
    }

    private static int recruit(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        PlayerRecord r = data.player(player.getUUID());
        int count = IntegerArgumentType.getInteger(ctx, "count");
        Settlement s = ownerHere(ctx, data);
        if (s == null || !s.realm.equals(r.realm)) return fail(ctx, "Нанимать можно только на своей земле.");
        if (Army.count(player) + count > r.armyLimit()) {
            return fail(ctx, "Твой предел бойцов: " + r.armyLimit() + " (звание " + r.rank() + ").");
        }
        if (s.population - count < 4) return fail(ctx, "В поселении не хватает людей.");
        if (!player.isCreative()) {
            int price = count * EMERALDS_PER_SOLDIER;
            if (player.getInventory().countItem(Items.EMERALD) < price) {
                return fail(ctx, "Нужно изумрудов: " + price);
            }
            player.getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.EMERALD), price,
                    player.inventoryMenu.getCraftSlots());
        }
        s.population -= count;
        Army.recruit(player, data, s, count);
        data.setDirty();
        reply(ctx, "Нанято бойцов: " + count);
        return 1;
    }

    private static int order(CommandContext<CommandSourceStack> ctx, SoldierEntity.Order order)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        List<SoldierEntity> army = Army.nearbyOwned(player, 64);
        if (army.isEmpty()) return fail(ctx, "Рядом нет твоих бойцов.");
        BlockPos target = null;
        if (order == SoldierEntity.Order.MOVE) {
            HitResult hit = player.pick(96, 0, false);
            if (hit.getType() == HitResult.Type.MISS) return fail(ctx, "Посмотри на точку, куда наступать.");
            target = BlockPos.containing(hit.getLocation()).above();
        }
        for (SoldierEntity soldier : army) {
            soldier.command(order, order == SoldierEntity.Order.HOLD ? soldier.blockPosition() : target);
        }
        reply(ctx, "Приказ получили бойцов: " + army.size());
        return 1;
    }

    private static int war(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return diplomacy(ctx, true);
    }

    private static int peace(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return diplomacy(ctx, false);
    }

    private static int diplomacy(CommandContext<CommandSourceStack> ctx, boolean war)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        PlayerRecord r = data.player(player.getUUID());
        if (!r.ruler) return fail(ctx, "Это решает только правитель.");
        String other = StringArgumentType.getString(ctx, "name").trim();
        if (data.world.realmSize(other) == 0 || other.equals(r.realm)) return fail(ctx, "Нет такого государства.");
        List<String> news = new ArrayList<>();
        if (war) {
            data.world.declareWar(r.realm, other, news);
        } else if (!data.world.atWar(r.realm, other)) {
            return fail(ctx, "Вы и так не воюете.");
        } else if (data.world.ruledByPlayer(other)) {
            return fail(ctx, "Мир с другим игроком пока не поддерживается.");
        } else if (player.getRandom().nextFloat() < 0.6f) {
            data.world.makePeace(r.realm, other, news);
        } else {
            return fail(ctx, other + " отвергает мир.");
        }
        news.forEach(line -> ServerEvents.broadcast(player.server, line));
        data.setDirty();
        return 1;
    }

    private static int government(CommandContext<CommandSourceStack> ctx, Government government)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        StateData data = data(ctx);
        PlayerRecord r = data.player(player.getUUID());
        if (!r.ruler) return fail(ctx, "Это решает только правитель.");
        for (Settlement s : data.world.settlements) {
            if (!s.realm.equals(r.realm) || s.government == government) continue;
            s.government = government;
            s.stability = Math.max(0, s.stability - 15);
        }
        data.setDirty();
        reply(ctx, "Новый строй: " + government.title);
        return 1;
    }

    private static int found(CommandContext<CommandSourceStack> ctx) {
        StateData data = data(ctx);
        Settlement s = settle(ctx, data);
        if (s == null) return 0;
        data.setDirty();
        reply(ctx, "Основано: " + s.name);
        return 1;
    }

    private static int skip(CommandContext<CommandSourceStack> ctx) {
        StateData data = data(ctx);
        ServerEvents.advance(ctx.getSource().getServer(), data, IntegerArgumentType.getInteger(ctx, "days"));
        reply(ctx, "Теперь день " + data.world.day + ".");
        return 1;
    }

    private static int rebel(CommandContext<CommandSourceStack> ctx) {
        StateData data = data(ctx);
        Settlement s = ownerHere(ctx, data);
        if (s == null) return fail(ctx, "Встань на территорию поселения.");
        List<String> news = new ArrayList<>();
        data.world.rebel(s, new Random(), news);
        data.world.cleanup(news);
        data.setDirty();
        news.forEach(line -> ServerEvents.broadcast(ctx.getSource().getServer(), line));
        return 1;
    }

    private static StateData data(CommandContext<CommandSourceStack> ctx) {
        return StateData.get(ctx.getSource().getServer());
    }

    private static Settlement ownerHere(CommandContext<CommandSourceStack> ctx, StateData data) {
        BlockPos pos = BlockPos.containing(ctx.getSource().getPosition());
        return data.world.ownerOfChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static void reply(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendFailure(Component.literal(text));
        return 0;
    }
}
