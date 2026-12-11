package dev.aibot.bot;

import com.mojang.authlib.GameProfile;
import dev.aibot.ai.Brain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Set;

/**
 * Бот = настоящий ServerPlayer без клиента (как fake player в Carpet).
 * Физика, урон, голод, инвентарь, коллизии работают ванильно.
 * Управление: "виртуальные клавиши" (forward/strafe/jump/sprint/sneak) + действия.
 */
public class BotPlayer extends ServerPlayer {

    // ---- виртуальные клавиши ----
    public float forward;   // -1..1  (W/S)
    public float strafe;    // -1..1  (+1 = влево)
    public boolean sprint;
    public boolean sneak;
    public boolean jumpHeld;

    // ---- добыча блока ----
    private BlockPos mineTarget;
    private float mineProgress;

    /** Автономный мозг; null или enabled=false = ручное управление командами. */
    public Brain brain;

    /** Приказ игрока (по умолчанию бот живёт сам) и кто его отдал. */
    public Order order = Order.AUTO;
    public java.util.UUID orderBy;
    /** Не пытаться лечь спать раньше этого тика (после неудачи). */
    public long nextSleepTry;

    /** Усталость и сытость (по мотивам Бори) и самостоятельные реплики. */
    public final dev.aibot.meter.Needs needs = new dev.aibot.meter.Needs();
    public final dev.aibot.talk.Chatter chatter = new dev.aibot.talk.Chatter();

    private BotPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
        super(server, level, profile, ClientInformation.createDefault());
    }

    // =====================================================================
    //  Создание / удаление
    // =====================================================================

    public static BotPlayer spawn(MinecraftServer server, ServerLevel level, String name,
                                  Vec3 pos, float yaw, float pitch, boolean forcePos) {
        GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
        BotPlayer bot = new BotPlayer(server, level, profile);
        bot.brain = new Brain();

        server.getPlayerList().placeNewPlayer(
                new BotConnection(), bot,
                new CommonListenerCookie(profile, 0, bot.clientInformation(), false));

        // если в сохранении была другая позиция - перебиваем (только при ручном спавне/респавне)
        if (forcePos) {
            bot.stopRiding();
            bot.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), yaw, pitch, true);
            bot.connection.resetPosition();
        }

        bot.setHealth(20.0F);
        bot.unsetRemoved();
        bot.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        // показывать все слои скина
        bot.getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7f);
        return bot;
    }

    /** Убрать бота с сервера (его инвентарь/позиция сохранятся как у обычного игрока). */
    public void leave() {
        MinecraftServer srv = level().getServer();
        srv.schedule(new TickTask(srv.getTickCount(), () ->
                connection.onDisconnect(new DisconnectionDetails(Component.literal("AI bot removed")))));
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        // сбрасываем здоровье/еду, чтобы сохранение не осталось "мёртвым", и убираем бота.
        // TODO: автореспавн (позже, когда будет ИИ)
        setHealth(20.0F);
        this.foodData = new FoodData();
        BotManager.onDeath(this);
        leave();
    }

    // =====================================================================
    //  Тик
    // =====================================================================

    @Override
    public void tick() {
        if (level().getServer().getTickCount() % 10 == 0) {
            connection.resetPosition();
            ((ServerLevel) level()).getChunkSource().move(this);
        }
        if (isAlive()) {
            needs.tick(this);
            chatter.tick(this);
        }
        if (brain != null && brain.enabled && isAlive()) {
            brain.tick(this);
        }
        applyControls();
        tickMining();
        try {
            super.tick();   // игровой режим, инвентарь, статусы
            doTick();       // физика (Player.tick -> aiStep -> travel)
        } catch (NullPointerException ignored) {
            // у фейкового соединения могут быть пустые поля в редких путях
        }
    }

    private void applyControls() {
        float mul = sneak ? 0.3F : 1.0F;
        this.zza = forward * mul;
        this.xxa = strafe * mul;
        setShiftKeyDown(sneak);
        setSprinting(sprint && forward > 0 && !sneak);
        setJumping(jumpHeld);
        if (jumpHeld && onGround()) {
            jumpFromGround();
        }
    }

    // =====================================================================
    //  Взгляд
    // =====================================================================

    public void look(float yaw, float pitch) {
        pitch = Mth.clamp(pitch, -90.0F, 90.0F);
        setYRot(yaw);
        setXRot(pitch);
        setYHeadRot(yaw);
    }

    public void lookAt(Vec3 target) {
        Vec3 d = target.subtract(getEyePosition());
        double h = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Mth.atan2(d.z, d.x) * 180.0 / Math.PI) - 90.0F;
        float pitch = (float) -(Mth.atan2(d.y, h) * 180.0 / Math.PI);
        look(yaw, pitch);
    }

    // =====================================================================
    //  Действия
    // =====================================================================

    public boolean isMining() { return mineTarget != null; }

    /** Отпустить все "клавиши" движения (добыча/бой/крафт стоят на месте). */
    public void releaseMovement() {
        forward = 0;
        strafe = 0;
        sprint = false;
        jumpHeld = false;
    }

    /** Ударить конкретное существо (если перезарядка атаки готова). */
    public boolean attackEntity(Entity target) {
        if (getAttackStrengthScale(0.5F) < 0.9F) return false;
        lookAt(target.getEyePosition());
        attack(target);
        swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        return true;
    }

    public void stopAll() {
        forward = 0;
        strafe = 0;
        sprint = false;
        sneak = false;
        jumpHeld = false;
        stopMining();
    }

    public void jump() {
        if (onGround()) {
            jumpFromGround();
        }
    }

    public void selectSlot(int slot0to8) {
        getInventory().setSelectedSlot(Mth.clamp(slot0to8, 0, 8));
    }

    /** Начать ломать блок: прогресс копится каждый тик как у игрока (зависит от инструмента). */
    public void startMining(BlockPos pos) {
        mineTarget = pos;
        mineProgress = 0;
    }

    public void stopMining() {
        if (mineTarget != null) {
            ((ServerLevel) level()).destroyBlockProgress(getId(), mineTarget, -1);
        }
        mineTarget = null;
        mineProgress = 0;
    }

    private void tickMining() {
        if (mineTarget == null) return;
        ServerLevel lvl = (ServerLevel) level();
        BlockState state = lvl.getBlockState(mineTarget);
        Vec3 center = Vec3.atCenterOf(mineTarget);

        if (state.isAir() || getEyePosition().distanceTo(center) > blockInteractionRange() + 1.0) {
            stopMining();
            return;
        }
        lookAt(center);
        swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);

        mineProgress += state.getDestroyProgress(this, lvl, mineTarget);
        lvl.destroyBlockProgress(getId(), mineTarget, Math.min(9, (int) (mineProgress * 10.0F)));

        if (mineProgress >= 1.0F) {
            BlockPos done = mineTarget;
            mineTarget = null;
            mineProgress = 0;
            gameMode.destroyBlock(done);
            lvl.destroyBlockProgress(getId(), done, -1);
        }
    }

    /** ПКМ по грани блока `against` (так игрок ставит блок). Блок встанет рядом с `against` со стороны `face`. */
    public boolean placeAgainst(BlockPos against, Direction face) {
        ServerLevel lvl = (ServerLevel) level();
        Vec3 hitPos = Vec3.atCenterOf(against).add(
                face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        lookAt(hitPos);
        BlockHitResult hit = new BlockHitResult(hitPos, face, against, false);
        InteractionResult r = gameMode.useItemOn(this, lvl, getItemInHand(InteractionHand.MAIN_HAND),
                InteractionHand.MAIN_HAND, hit);
        if (r.consumesAction()) {
            swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
            return true;
        }
        return false;
    }

    /** Ударить ближайшее живое существо в радиусе 3 блоков (с учётом кулдауна атаки). */
    public boolean attackNearest() {
        if (getAttackStrengthScale(0.5F) < 0.9F) return false;
        Entity target = level().getEntities(this, getBoundingBox().inflate(3.0),
                        e -> e instanceof LivingEntity le && le.isAlive() && !e.isSpectator())
                .stream()
                .min(Comparator.comparingDouble(this::distanceToSqr))
                .orElse(null);
        if (target == null) return false;
        lookAt(target.getEyePosition());
        attack(target);
        swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        return true;
    }
}
