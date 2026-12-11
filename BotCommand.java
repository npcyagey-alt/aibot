package dev.aibot.bot;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** /aibot <действие> <имя_бота> ...  Тестовое управление; потом то же самое будет вызывать ИИ. */
public final class BotCommand {

    private static final SimpleCommandExceptionType NO_BOT =
            new SimpleCommandExceptionType(Component.literal("Бот с таким именем не найден"));

    private BotCommand() { }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("aibot")
                .then(Commands.literal("spawn").then(botArg().executes(BotCommand::spawn)))
                .then(Commands.literal("remove").then(botArg().executes(cx -> {
                    BotPlayer b = bot(cx);
                    BotManager.forget(b.getGameProfile().name());
                    b.leave();
                    return ok(cx);
                })))
                .then(Commands.literal("brain").then(botArg()
                        .then(Commands.literal("on").executes(cx -> {
                            BotPlayer b = bot(cx);
                            b.stopAll();
                            if (b.brain == null) b.brain = new dev.aibot.ai.Brain();
                            b.brain.enabled = true;
                            return ok(cx);
                        }))
                        .then(Commands.literal("off").executes(cx -> {
                            BotPlayer b = bot(cx);
                            if (b.brain != null) b.brain.enabled = false;
                            b.stopAll();
                            return ok(cx);
                        }))))
                .then(Commands.literal("status").then(botArg().executes(BotCommand::status)))
                .then(Commands.literal("order").then(botArg().then(
                        Commands.argument("what", StringArgumentType.word()).executes(cx -> {
                            BotPlayer b = bot(cx);
                            Order o = Order.parse(StringArgumentType.getString(cx, "what"));
                            if (o == null) {
                                cx.getSource().sendFailure(Component.literal("Приказы: follow, stay, auto, home, wood"));
                                return 0;
                            }
                            Orders.give(b, cx.getSource().getPlayerOrException(), o);
                            return 1;
                        }))))
                .then(Commands.literal("menu").then(botArg().executes(cx -> {
                    Orders.menu(bot(cx), cx.getSource().getPlayerOrException());
                    return 1;
                })))
                .then(Commands.literal("sethome").then(botArg().executes(cx -> {
                    BotPlayer b = bot(cx);
                    BlockPos bed = Orders.findBedNear(cx.getSource().getPlayerOrException(), 6);
                    if (bed == null) {
                        cx.getSource().sendFailure(Component.literal("Рядом с тобой нет кровати (поставь её в радиусе 6 блоков)"));
                        return 0;
                    }
                    Home.set(b, bed);
                    return ok(cx);
                })))
                .then(Commands.literal("needs").then(botArg().executes(cx -> {
                    BotPlayer b = bot(cx);
                    String s = String.format(java.util.Locale.ROOT, "энергия %.2f/10 (пояс %d из 3)%s, сытость %.1f/10",
                            b.needs.energy, b.needs.level(), b.needs.exhausted() ? ", ОТДЫХАЕТ" : "", b.needs.satiety(b));
                    cx.getSource().sendSuccess(() -> Component.literal(s), false);
                    return 1;
                })))
                .then(Commands.literal("energy").then(botArg().then(
                        Commands.argument("value", FloatArgumentType.floatArg(0, 10)).executes(cx -> {
                            bot(cx).needs.set(FloatArgumentType.getFloat(cx, "value"));
                            return ok(cx);
                        }))))
                .then(Commands.literal("say").then(botArg().then(
                        Commands.argument("key", StringArgumentType.word()).executes(cx -> {
                            BotPlayer b = bot(cx);
                            String key = StringArgumentType.getString(cx, "key");
                            if (!dev.aibot.talk.Say.say(b, key, java.util.Set.of(), java.util.Map.of())) {
                                cx.getSource().sendFailure(Component.literal("Нет подходящей фразы: " + key));
                                return 0;
                            }
                            return 1;
                        }))))
                .then(simple("stop", BotPlayer::stopAll))
                .then(simple("forward", b -> b.forward = 1))
                .then(simple("back", b -> b.forward = -1))
                .then(simple("left", b -> b.strafe = 1))
                .then(simple("right", b -> b.strafe = -1))
                .then(simple("jump", BotPlayer::jump))
                .then(simple("sprint", b -> b.sprint = !b.sprint))
                .then(simple("sneak", b -> b.sneak = !b.sneak))
                .then(simple("attack", BotPlayer::attackNearest))
                .then(simple("unmine", BotPlayer::stopMining))
                .then(Commands.literal("look").then(botArg()
                        .then(Commands.argument("yaw", FloatArgumentType.floatArg())
                                .then(Commands.argument("pitch", FloatArgumentType.floatArg())
                                        .executes(c -> {
                                            bot(c).look(FloatArgumentType.getFloat(c, "yaw"),
                                                    FloatArgumentType.getFloat(c, "pitch"));
                                            return ok(c);
                                        })))))
                .then(Commands.literal("lookat").then(botArg()
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> {
                                    BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                                    bot(c).lookAt(Vec3.atCenterOf(p));
                                    return ok(c);
                                }))))
                .then(Commands.literal("mine").then(botArg()
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> {
                                    bot(c).startMining(BlockPosArgument.getBlockPos(c, "pos"));
                                    return ok(c);
                                }))))
                .then(Commands.literal("place").then(botArg()
                        .then(Commands.argument("against", BlockPosArgument.blockPos())
                                .then(Commands.argument("face", StringArgumentType.word())
                                        .suggests((c, sb) -> {
                                            for (Direction dir : Direction.values()) sb.suggest(dir.getName());
                                            return sb.buildFuture();
                                        })
                                        .executes(c -> {
                                            Direction face = Direction.byName(StringArgumentType.getString(c, "face"));
                                            if (face == null) {
                                                throw new SimpleCommandExceptionType(
                                                        Component.literal("Грань: up/down/north/south/east/west")).create();
                                            }
                                            boolean placed = bot(c).placeAgainst(
                                                    BlockPosArgument.getBlockPos(c, "against"), face);
                                            c.getSource().sendSuccess(
                                                    () -> Component.literal(placed ? "Поставил" : "Не получилось"), false);
                                            return placed ? 1 : 0;
                                        })))))
                .then(Commands.literal("hotbar").then(botArg()
                        .then(Commands.argument("slot", IntegerArgumentType.integer(1, 9))
                                .executes(c -> {
                                    bot(c).selectSlot(IntegerArgumentType.getInteger(c, "slot") - 1);
                                    return ok(c);
                                }))))
        );
    }

    // ---------- helpers ----------

    private static RequiredArgumentBuilder<CommandSourceStack, String> botArg() {
        return Commands.argument("name", StringArgumentType.word());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> simple(String literal, Consumer<BotPlayer> action) {
        return Commands.literal(literal).then(botArg().executes(c -> {
            action.accept(bot(c));
            return ok(c);
        }));
    }

    private static BotPlayer bot(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "name");
        ServerPlayer p = c.getSource().getServer().getPlayerList().getPlayerByName(name);
        if (p instanceof BotPlayer b) return b;
        throw NO_BOT.create();
    }

    private static int ok(CommandContext<CommandSourceStack> c) {
        c.getSource().sendSuccess(() -> Component.literal("ok"), false);
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        BotPlayer b = bot(c);
        var inv = b.getInventory();
        String s = String.format("%s | задача: %s | HP %.0f | еда %d | поз %d %d %d | брёвна %d, булыжник %d, уголь %d, сырое железо %d, слитки %d, алмазы %d, еда %d",
                b.getGameProfile().name(),
                b.brain == null ? "-" : (b.brain.enabled ? b.brain.status() : "выключен"),
                b.getHealth(), b.getFoodData().getFoodLevel(),
                b.blockPosition().getX(), b.blockPosition().getY(), b.blockPosition().getZ(),
                dev.aibot.ai.Inv.count(b, dev.aibot.ai.Recipes.LOG),
                dev.aibot.ai.Inv.count(b, dev.aibot.ai.Recipes.COBBLE),
                dev.aibot.ai.Inv.count(b, dev.aibot.ai.Inv.of(net.minecraft.world.item.Items.COAL)),
                dev.aibot.ai.Inv.count(b, dev.aibot.ai.Inv.of(net.minecraft.world.item.Items.RAW_IRON)),
                dev.aibot.ai.Inv.count(b, dev.aibot.ai.Recipes.IRON),
                dev.aibot.ai.Inv.count(b, dev.aibot.ai.Recipes.DIAMOND),
                dev.aibot.ai.Inv.count(b, dev.aibot.ai.Inv.FOOD));
        c.getSource().sendSuccess(() -> Component.literal(s), false);
        return 1;
    }

    private static int spawn(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        String name = StringArgumentType.getString(c, "name");
        if (src.getServer().getPlayerList().getPlayerByName(name) != null) {
            throw new SimpleCommandExceptionType(Component.literal("Игрок с таким именем уже в игре")).create();
        }
        BotPlayer.spawn(src.getServer(), src.getLevel(), name, src.getPosition(),
                src.getRotation().y, src.getRotation().x, true);
        BotManager.add(name, src.getPosition());
        src.sendSuccess(() -> Component.literal("Бот " + name + " создан"), true);
        return 1;
    }
}
