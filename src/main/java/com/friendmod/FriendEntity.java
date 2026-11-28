package com.friendmod;

import net.minecraft.block.BlockState;
import net.minecraft.block.CropBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Сам Друг: тело, задания, эмоции и "жизнь".
 * Разговоры живут в отдельном файле FriendChat.java.
 */
public class FriendEntity extends PathAwareEntity {

    // ===================== Эмоции (анимации) =====================

    public static final class Emote {
        public static final int NONE = 0, WAVE = 1, CHEER = 2, DANCE = 3, SIT = 4, NOD = 5,
                SHAKE = 6, THINK = 7, SAD = 8, SLEEP = 9, TALK = 10;
    }

    private static final TrackedData<Integer> EMOTE =
            DataTracker.registerData(FriendEntity.class, TrackedDataHandlerRegistry.INTEGER);

    // ===================== Задания =====================

    public enum Task { FOLLOW, STAY, GATHER, HUNT, HARVEST, DELIVER }

    public enum Resource {
        //     что (вин. п.)  чего (род. п.)  сколько  инструмент           нужен воздух  радиус
        WOOD ("дерево",       "дерева",       16,      Items.IRON_AXE,      false,        16, 10),
        STONE("камень",       "камня",        32,      Items.IRON_PICKAXE,  true,         12, 6),
        COAL ("уголь",        "угля",         8,       Items.IRON_PICKAXE,  true,         20, 12),
        IRON ("железо",       "железа",       6,       Items.IRON_PICKAXE,  true,         20, 12);

        final String what, ofWhat;
        final int goal;
        final Item tool;
        final boolean needsAir;
        final int rangeH, rangeV;

        Resource(String what, String ofWhat, int goal, Item tool, boolean needsAir, int rangeH, int rangeV) {
            this.what = what; this.ofWhat = ofWhat; this.goal = goal; this.tool = tool;
            this.needsAir = needsAir; this.rangeH = rangeH; this.rangeV = rangeV;
        }

        boolean matches(BlockState s) {
            return switch (this) {
                case WOOD -> s.isIn(BlockTags.LOGS);
                case STONE -> s.isIn(BlockTags.BASE_STONE_OVERWORLD);
                case COAL -> s.isIn(BlockTags.COAL_ORES);
                case IRON -> s.isIn(BlockTags.IRON_ORES);
            };
        }
    }

    private static final int BREAK_TIME = 20;
    private static final int HUNT_GOAL = 3;

    // ===================== Память =====================

    private UUID ownerUuid;
    private final SimpleInventory inventory = new SimpleInventory(27);
    private Task task = Task.FOLLOW;
    private Resource resource = Resource.WOOD;
    private BlockPos targetBlock;
    private LivingEntity targetMob;
    private final Set<BlockPos> blacklist = new HashSet<>();
    private int progress, breakTimer, stuckTimer, searchCooldown, attackCooldown, repathTimer, deliverTimer;
    private String pendingReply;
    private int replyDelay;
    private int emoteTicks;

    // То, что Друг помнит о тебе (сохраняется в мире)
    String ownerNick = "";
    final List<String> likes = new ArrayList<>();
    int friendship = 50;          // 0..100
    int statBlocks, statMonsters, statAnimals, statCrops, statDeliveries;

    // "Живость"
    private int idleTalkTimer = 1200;
    private int reactCooldown, petCooldown, hurtTalkCooldown;
    private float lastOwnerHealth = -1;
    private boolean ownerAway, greetedMorning, warnedNight;

    public final FriendChat chat = new FriendChat(this);

    public FriendEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        this.setPersistent();
        this.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0f);
    }

    public static DefaultAttributeContainer.Builder createFriendAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 40.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 3.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48.0);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(EMOTE, Emote.NONE);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(8, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
        this.goalSelector.add(9, new LookAroundGoal(this));
    }

    // ===================== Эмоции =====================

    public int getEmote() {
        return this.dataTracker.get(EMOTE);
    }

    /** Показать эмоцию на ticks тиков (20 тиков = 1 секунда). -1 = пока не отменят. */
    public void emote(int emote, int ticks) {
        int current = getEmote();
        boolean sitting = current == Emote.SIT || current == Emote.SLEEP;
        if (emote == Emote.TALK && (current != Emote.NONE)) return; // не перебиваем другую эмоцию болтовнёй
        if (sitting && emote != Emote.NONE && emote != Emote.SIT && emote != Emote.SLEEP
                && emote != Emote.NOD && emote != Emote.SHAKE) return; // сидя не танцуем
        this.dataTracker.set(EMOTE, emote);
        emoteTicks = ticks;
        if (emote == Emote.CHEER && isOnGround()) getJumpControl().setActive();
    }

    public boolean isSitting() {
        int e = getEmote();
        return e == Emote.SIT || e == Emote.SLEEP;
    }

    public void particles(ParticleEffect type, int count) {
        if (getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(type, getX(), getY() + 2.1, getZ(), count, 0.3, 0.2, 0.3, 0.02);
        }
    }

    public void changeFriendship(int delta) {
        friendship = Math.max(0, Math.min(100, friendship + delta));
    }

    // ===================== Хозяин =====================

    public PlayerEntity getOwner() {
        return ownerUuid == null ? null : getWorld().getPlayerByUuid(ownerUuid);
    }

    public boolean isOwner(PlayerEntity player) {
        return ownerUuid == null || ownerUuid.equals(player.getUuid());
    }

    public void claimOwner(PlayerEntity player) {
        if (ownerUuid == null) ownerUuid = player.getUuid();
    }

    /** Как Друг обращается к хозяину. */
    public String ownerName(PlayerEntity fallback) {
        if (!ownerNick.isEmpty()) return ownerNick;
        return fallback != null ? fallback.getName().getString() : "друг";
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.getAttacker() instanceof PlayerEntity p && p.getUuid().equals(ownerUuid)) return false;
        boolean result = super.damage(source, amount);
        if (result && !getWorld().isClient) {
            if (isSitting()) emote(Emote.NONE, 0); // вскочил
            if (hurtTalkCooldown <= 0) {
                hurtTalkCooldown = 200;
                particles(ParticleTypes.ANGRY_VILLAGER, 3);
                if (getHealth() < 12) say(pick("Мне нужна помощь! Дай мне еды (ПКМ едой по мне).", "Ох, я ранен..."));
                else say(pick("Ай!", "Эй, больно же!", "Ну всё, держись!"));
            }
        }
        return result;
    }

    @Override
    public void onDeath(DamageSource damageSource) {
        if (!getWorld().isClient) {
            ItemScatterer.spawn(getWorld(), this, inventory);
            say("Ой... я погиб. Призови меня снова командой /friend");
        }
        super.onDeath(damageSource);
    }

    // ПКМ по Другу: покормить или погладить
    @Override
    protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
        if (getWorld().isClient) return ActionResult.SUCCESS;

        ItemStack stack = player.getStackInHand(hand);
        FoodComponent food = stack.get(DataComponentTypes.FOOD);
        if (food != null) {
            if (getHealth() >= getMaxHealth()) {
                say(pick("Спасибо, я не голоден!", "Я сыт, оставь себе."));
            } else {
                heal(Math.max(2, food.nutrition() * 2));
                stack.decrementUnlessCreative(1, player);
                playSound(SoundEvents.ENTITY_GENERIC_EAT, 1.0f, 1.0f);
                particles(ParticleTypes.HEART, 3);
                changeFriendship(2);
                emote(Emote.CHEER, 30);
                say(pick("Ням! Спасибо!", "Вкуснотища!", "Ммм, сразу полегчало!"));
            }
            return ActionResult.SUCCESS;
        }

        if (petCooldown <= 0) {
            petCooldown = 60;
            changeFriendship(1);
            particles(ParticleTypes.HEART, 2);
            emote(pick(Emote.WAVE, Emote.CHEER, Emote.NOD), 40);
            say(pick("Хе-хе, щекотно!", "Привет-привет!", "Я тоже рад тебя видеть!", "Что делаем, " + ownerName(player) + "?",
                    "Нажми R, если хочешь о чём-то попросить."));
        }
        return ActionResult.SUCCESS;
    }

    // ===================== Главный цикл =====================

    @Override
    protected void mobTick() {
        super.mobTick();
        if (attackCooldown > 0) attackCooldown--;
        if (reactCooldown > 0) reactCooldown--;
        if (petCooldown > 0) petCooldown--;
        if (hurtTalkCooldown > 0) hurtTalkCooldown--;
        if (replyDelay > 0 && --replyDelay == 0 && pendingReply != null) {
            say(pendingReply);
            pendingReply = null;
        }
        if (age % 40 == 0 && getHealth() < getMaxHealth()) heal(1.0f);

        tickEmote();

        PlayerEntity owner = getOwner();
        tickLife(owner);

        switch (task) {
            case FOLLOW -> tickFollow(owner);
            case STAY -> tickStay();
            case GATHER -> tickGather();
            case HUNT -> tickHunt();
            case HARVEST -> tickHarvest();
            case DELIVER -> tickDeliver(owner);
        }
    }

    private void tickEmote() {
        int e = getEmote();
        if (e == Emote.NONE) return;
        if (emoteTicks > 0 && --emoteTicks == 0) {
            this.dataTracker.set(EMOTE, Emote.NONE);
            return;
        }
        if (e == Emote.DANCE) {
            if (age % 12 == 0 && isOnGround()) getJumpControl().setActive();
            if (age % 8 == 0) particles(ParticleTypes.NOTE, 1);
        }
        if (e == Emote.SLEEP && age % 40 == 0 && getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 1.2, getZ(), 1, 0.1, 0.1, 0.1, 0.0);
        }
        if (isSitting()) getNavigation().stop();
    }

    /** Друг сам что-то говорит и реагирует на мир вокруг. */
    private void tickLife(PlayerEntity owner) {
        if (owner == null) return;
        double dist = squaredDistanceTo(owner);
        boolean idle = task == Task.FOLLOW || task == Task.STAY;

        // Хозяина ранили
        float hp = owner.getHealth();
        if (lastOwnerHealth >= 0 && hp < lastOwnerHealth - 0.5f && hp > 0 && reactCooldown <= 0 && dist < 24 * 24) {
            reactCooldown = 400;
            say(pick("Эй, ты в порядке?!", "Держись, я рядом!", "Кто тебя обидел?! Сейчас разберусь!",
                    "Осторожнее, " + ownerName(owner) + "!"));
        }
        lastOwnerHealth = hp;

        // Хозяин ушёл и вернулся
        if (dist > 40 * 40) ownerAway = true;
        else if (ownerAway && dist < 8 * 8) {
            ownerAway = false;
            emote(Emote.WAVE, 40);
            say(pick("О, ты вернулся! Я скучал!", "Наконец-то! Где ты был?", "Ура, " + ownerName(owner) + " снова тут!"));
        }

        // Утро и ночь
        long time = getWorld().getTimeOfDay() % 24000L;
        if (time < 300) {
            if (!greetedMorning && dist < 32 * 32) {
                greetedMorning = true;
                emote(Emote.WAVE, 40);
                say(pick("Доброе утро! Новый день — новые приключения!", "Утро! Солнышко встало, монстры сгорают.",
                        "С добрым утром, " + ownerName(owner) + "!"));
            }
        } else {
            greetedMorning = false;
        }
        if (time > 12800 && time < 13200) {
            if (!warnedNight && dist < 32 * 32) {
                warnedNight = true;
                say(pick("Темнеет! Держись рядом, я защищу.", "Скоро ночь. Может, построим укрытие или поспим?",
                        "Солнце садится... Слышишь, как зомби просыпаются?"));
            }
        } else if (time < 12800) {
            warnedNight = false;
        }

        // Иногда сам заводит разговор
        if (idle && dist < 20 * 20 && --idleTalkTimer <= 0) {
            idleTalkTimer = 1800 + getRandom().nextInt(2400); // 1.5 - 3.5 минуты
            chat.idleChatter(owner);
        }

        // Мелкие "живые" движения
        if (idle && !isSitting() && getEmote() == Emote.NONE && getRandom().nextInt(900) == 0) {
            emote(pick(Emote.NOD, Emote.THINK, Emote.WAVE), 40);
        }
    }

    void setTask(Task newTask) {
        task = newTask;
        targetBlock = null;
        targetMob = null;
        progress = 0;
        breakTimer = 0;
        stuckTimer = 0;
        searchCooldown = 0;
        repathTimer = 0;
        deliverTimer = 0;
        blacklist.clear();
        getNavigation().stop();
        if (isSitting()) emote(Emote.NONE, 0);
    }

    // ---------- Идти за хозяином и защищать ----------
    private void tickFollow(PlayerEntity owner) {
        equip(Items.IRON_SWORD);
        if (owner == null) return;

        if (targetMob != null && (!targetMob.isAlive() || targetMob.squaredDistanceTo(owner) > 20 * 20)) targetMob = null;
        if (targetMob == null && age % 10 == 0) targetMob = findMonsterNear(owner, 10);
        if (targetMob != null) {
            fight(targetMob);
            return;
        }

        double d = squaredDistanceTo(owner);
        if (d > 32 * 32) {
            teleportTo(owner);
        } else if (d > 3 * 3) {
            if (--repathTimer <= 0) {
                getNavigation().startMovingTo(owner, 1.1);
                repathTimer = 10;
            }
        } else {
            getNavigation().stop();
            getLookControl().lookAt(owner, 30f, 30f);
        }
    }

    // ---------- Стоять / сидеть ----------
    private void tickStay() {
        equip(Items.IRON_SWORD);
        if (targetMob != null && (!targetMob.isAlive() || squaredDistanceTo(targetMob) > 12 * 12)) targetMob = null;
        if (targetMob == null && age % 10 == 0) {
            targetMob = findMonsterNear(this, 6);
            if (targetMob != null && isSitting()) {
                emote(Emote.NONE, 0);
                say("Монстр! Встаю!");
            }
        }
        if (targetMob != null) fight(targetMob);
        else getNavigation().stop();
    }

    // ---------- Добывать блоки ----------
    private void tickGather() {
        equip(resource.tool);
        pickupItems();

        if (progress >= resource.goal || isInventoryFull()) {
            finishWork("Готово! Несу тебе " + resource.what + ".");
            return;
        }
        if (targetBlock != null && !resource.matches(getWorld().getBlockState(targetBlock))) targetBlock = null;
        if (targetBlock == null) {
            if (--searchCooldown > 0) return;
            searchCooldown = 20;
            targetBlock = findBlock();
            breakTimer = 0;
            stuckTimer = 0;
            if (targetBlock == null) {
                if (progress > 0) {
                    finishWork("Больше не вижу " + resource.ofWhat + " рядом. Несу то, что нашёл.");
                } else {
                    emote(Emote.SHAKE, 40);
                    say("Не вижу тут " + resource.ofWhat + "... Отведи меня туда, где оно есть.");
                    setTask(Task.FOLLOW);
                }
                return;
            }
        }
        if (workOnBlock(targetBlock, 25.0)) {
            breakTimer++;
            if (breakTimer % 5 == 0) swingHand(Hand.MAIN_HAND);
            getWorld().setBlockBreakingInfo(getId(), targetBlock, Math.min(9, breakTimer * 10 / BREAK_TIME));
            if (breakTimer >= BREAK_TIME) {
                getWorld().setBlockBreakingInfo(getId(), targetBlock, -1);
                getWorld().breakBlock(targetBlock, true, this);
                progress++;
                statBlocks++;
                targetBlock = null;
                breakTimer = 0;
                searchCooldown = 0;
                if (progress == resource.goal / 2) say(pick("Половина есть!", "Уже " + progress + ", работаю дальше!"));
            }
        }
    }

    // ---------- Охота ----------
    private void tickHunt() {
        equip(Items.IRON_SWORD);
        pickupItems();

        if (progress >= HUNT_GOAL || isInventoryFull()) {
            finishWork("Вот, добыл еды!");
            return;
        }
        if (targetMob != null && !targetMob.isAlive()) {
            progress++;
            statAnimals++;
            targetMob = null;
            searchCooldown = 20;
        }
        if (targetMob == null) {
            if (--searchCooldown > 0) return;
            searchCooldown = 20;
            targetMob = findAnimal();
            stuckTimer = 0;
            if (targetMob == null) {
                if (progress > 0) {
                    finishWork("Больше животных не вижу. Несу что есть.");
                } else {
                    emote(Emote.SHAKE, 40);
                    say("Не вижу рядом животных... Пойдём поищем вместе.");
                    setTask(Task.FOLLOW);
                }
                return;
            }
        }
        fight(targetMob);
        if (++stuckTimer > 600) targetMob = null;
    }

    // ---------- Урожай ----------
    private void tickHarvest() {
        equip(Items.IRON_HOE);
        pickupItems();

        if (isInventoryFull()) {
            finishWork("Карманы полные! Несу урожай.");
            return;
        }
        if (targetBlock != null && !isMatureCrop(getWorld().getBlockState(targetBlock))) targetBlock = null;
        if (targetBlock == null) {
            if (--searchCooldown > 0) return;
            searchCooldown = 10;
            targetBlock = findCrop();
            stuckTimer = 0;
            if (targetBlock == null) {
                if (progress > 0) {
                    finishWork("Всё собрал и посадил заново! Несу урожай.");
                } else {
                    emote(Emote.SHAKE, 40);
                    say("Не вижу спелого урожая рядом.");
                    setTask(Task.FOLLOW);
                }
                return;
            }
        }
        if (workOnBlock(targetBlock, 9.0)) {
            swingHand(Hand.MAIN_HAND);
            BlockState state = getWorld().getBlockState(targetBlock);
            if (state.getBlock() instanceof CropBlock crop) {
                getWorld().breakBlock(targetBlock, true, this);
                getWorld().setBlockState(targetBlock, crop.withAge(0));
                progress++;
                statCrops++;
            }
            targetBlock = null;
            searchCooldown = 5;
        }
    }

    // ---------- Принести вещи ----------
    private void tickDeliver(PlayerEntity owner) {
        deliverTimer++;
        if (deliverTimer < 30) {
            pickupItems();
            getNavigation().stop();
            return;
        }
        if (owner == null) {
            setTask(Task.STAY);
            return;
        }
        if (inventory.isEmpty()) {
            setTask(Task.FOLLOW);
            return;
        }
        double d = squaredDistanceTo(owner);
        if (d > 48 * 48) {
            teleportTo(owner);
        } else if (d > 2.5 * 2.5) {
            if (--repathTimer <= 0) {
                getNavigation().startMovingTo(owner, 1.2);
                repathTimer = 10;
            }
        } else {
            for (int i = 0; i < inventory.size(); i++) {
                ItemStack stack = inventory.removeStack(i);
                if (!stack.isEmpty()) owner.getInventory().offerOrDrop(stack);
            }
            swingHand(Hand.MAIN_HAND);
            statDeliveries++;
            setTask(Task.FOLLOW);
            emote(Emote.CHEER, 30);
            particles(ParticleTypes.HAPPY_VILLAGER, 5);
            say(pick("Держи!", "Вот, это тебе!", "Принёс! Что дальше?", "Доставка от лучшего друга!"));
        }
    }

    private void finishWork(String message) {
        if (targetBlock != null) getWorld().setBlockBreakingInfo(getId(), targetBlock, -1);
        setTask(Task.DELIVER);
        say(message);
    }

    // ===================== Помощники =====================

    private boolean workOnBlock(BlockPos pos, double reachSq) {
        Vec3d center = Vec3d.ofCenter(pos);
        getLookControl().lookAt(center.x, center.y, center.z);
        if (getEyePos().squaredDistanceTo(center) <= reachSq) {
            getNavigation().stop();
            return true;
        }
        if (--repathTimer <= 0) {
            getNavigation().startMovingTo(center.x, pos.getY(), center.z, 1.0);
            repathTimer = 20;
        }
        if (++stuckTimer > 200) {
            blacklist.add(pos);
            if (task == Task.GATHER) getWorld().setBlockBreakingInfo(getId(), pos, -1);
            targetBlock = null;
            searchCooldown = 0;
            breakTimer = 0;
        }
        return false;
    }

    private void fight(LivingEntity target) {
        getLookControl().lookAt(target, 30f, 30f);
        double d = squaredDistanceTo(target);
        if (d > 4.0) {
            if (--repathTimer <= 0) {
                getNavigation().startMovingTo(target, 1.2);
                repathTimer = 8;
            }
        } else {
            getNavigation().stop();
        }
        if (d <= 6.0 && attackCooldown <= 0) {
            swingHand(Hand.MAIN_HAND);
            tryAttack(target);
            attackCooldown = 12;
            if (!target.isAlive() && target instanceof HostileEntity) {
                statMonsters++;
                if (getRandom().nextInt(3) == 0) say(pick("Получай!", "Ещё один готов!", "Не трогай моего друга!", "Изи!"));
            }
        }
    }

    private BlockPos findBlock() {
        BlockPos origin = getBlockPos();
        for (BlockPos p : BlockPos.iterateOutwards(origin, resource.rangeH, resource.rangeV, resource.rangeH)) {
            if (blacklist.contains(p)) continue;
            if (!resource.matches(getWorld().getBlockState(p))) continue;
            if (resource.needsAir && !touchesAir(p)) continue;
            return p.toImmutable();
        }
        return null;
    }

    private BlockPos findCrop() {
        BlockPos origin = getBlockPos();
        for (BlockPos p : BlockPos.iterateOutwards(origin, 16, 4, 16)) {
            if (blacklist.contains(p)) continue;
            if (isMatureCrop(getWorld().getBlockState(p))) return p.toImmutable();
        }
        return null;
    }

    private static boolean isMatureCrop(BlockState s) {
        return s.getBlock() instanceof CropBlock crop && crop.isMature(s);
    }

    private boolean touchesAir(BlockPos p) {
        for (Direction dir : Direction.values()) {
            if (getWorld().getBlockState(p.offset(dir)).isAir()) return true;
        }
        return false;
    }

    private LivingEntity findMonsterNear(Entity center, double radius) {
        List<HostileEntity> list = getWorld().getEntitiesByClass(HostileEntity.class,
                center.getBoundingBox().expand(radius),
                e -> e.isAlive() && !(e instanceof EndermanEntity) && !(e instanceof ZombifiedPiglinEntity));
        return list.stream().min(Comparator.comparingDouble(e -> squaredDistanceTo(e))).orElse(null);
    }

    private LivingEntity findAnimal() {
        List<AnimalEntity> list = getWorld().getEntitiesByClass(AnimalEntity.class,
                getBoundingBox().expand(24, 8, 24),
                a -> a.isAlive() && !a.isBaby() && (a instanceof CowEntity || a instanceof PigEntity
                        || a instanceof ChickenEntity || a instanceof SheepEntity || a instanceof RabbitEntity));
        return list.stream().min(Comparator.comparingDouble(a -> squaredDistanceTo(a))).orElse(null);
    }

    private void pickupItems() {
        List<ItemEntity> items = getWorld().getEntitiesByClass(ItemEntity.class,
                getBoundingBox().expand(4, 3, 4), e -> e.isAlive() && !e.getStack().isEmpty());
        for (ItemEntity item : items) {
            ItemStack stack = item.getStack();
            int before = stack.getCount();
            ItemStack rest = inventory.addStack(stack.copy());
            int taken = before - rest.getCount();
            if (taken > 0) sendPickup(item, taken);
            if (rest.isEmpty()) item.discard();
            else item.setStack(rest);
        }
    }

    private boolean isInventoryFull() {
        for (int i = 0; i < inventory.size(); i++) {
            if (inventory.getStack(i).isEmpty()) return false;
        }
        return true;
    }

    private void equip(Item item) {
        if (!getMainHandStack().isOf(item)) equipStack(EquipmentSlot.MAINHAND, new ItemStack(item));
    }

    private void teleportTo(PlayerEntity player) {
        getNavigation().stop();
        requestTeleport(player.getX(), player.getY(), player.getZ());
    }

    String pick(String... options) {
        return options[getRandom().nextInt(options.length)];
    }

    int pick(int... options) {
        return options[getRandom().nextInt(options.length)];
    }

    // ===================== Речь =====================

    public void say(String text) {
        if (getWorld() instanceof ServerWorld sw) {
            Text msg = Text.literal("<")
                    .append(Text.literal(getName().getString()).formatted(Formatting.GREEN))
                    .append("> " + text);
            sw.getServer().getPlayerManager().broadcast(msg, false);
            emote(Emote.TALK, 30);
        }
    }

    /** Ответить чуть позже, чтобы ответ появился после сообщения игрока. */
    void reply(String text, boolean delayed) {
        if (delayed) {
            pendingReply = text;
            replyDelay = 15;
        } else {
            say(text);
        }
    }

    String statusText() {
        if (getEmote() == Emote.SLEEP) return "Хррр... то есть, я сплю.";
        if (getEmote() == Emote.SIT) return "Сижу, отдыхаю.";
        return switch (task) {
            case FOLLOW -> "Иду за тобой и защищаю от монстров.";
            case STAY -> "Стою и жду тебя.";
            case GATHER -> "Добываю " + resource.what + ": " + progress + " из " + resource.goal + ".";
            case HUNT -> "Охочусь: " + progress + " из " + HUNT_GOAL + ".";
            case HARVEST -> "Собираю урожай, уже собрал " + progress + ".";
            case DELIVER -> "Несу тебе вещи!";
        };
    }

    /** Команды из меню (R) и из чата. */
    public void handleCommand(String cmd, PlayerEntity player, boolean delayed) {
        switch (cmd) {
            case "follow" -> { setTask(Task.FOLLOW); emote(Emote.NOD, 20); reply(pick("Иду за тобой!", "Уже бегу!", "Я рядом!"), delayed); }
            case "stay" -> { setTask(Task.STAY); emote(Emote.NOD, 20); reply(pick("Хорошо, жду здесь.", "Стою тут.", "Ладно, подожду."), delayed); }
            case "wood" -> startGather(Resource.WOOD, pick("Пошёл рубить деревья!", "Топор наточен, иду за деревом!"), delayed);
            case "stone" -> startGather(Resource.STONE, pick("Пойду накопаю камня!", "Камень так камень!"), delayed);
            case "coal" -> startGather(Resource.COAL, "Ищу уголь!", delayed);
            case "iron" -> startGather(Resource.IRON, "Ищу железную руду!", delayed);
            case "food" -> { setTask(Task.HUNT); emote(Emote.NOD, 20); reply(pick("Пойду поохочусь, принесу еды!", "Сейчас будет ужин!"), delayed); }
            case "harvest" -> { setTask(Task.HARVEST); emote(Emote.NOD, 20); reply("Соберу урожай и посажу заново!", delayed); }
            case "give" -> {
                if (inventory.isEmpty()) {
                    emote(Emote.SHAKE, 30);
                    reply("У меня ничего нет.", delayed);
                } else {
                    setTask(Task.DELIVER);
                    deliverTimer = 30;
                    reply("Несу вещи!", delayed);
                }
            }
            case "tp" -> { setTask(Task.FOLLOW); teleportTo(player); emote(Emote.WAVE, 30); reply("Я тут!", delayed); }
            case "status" -> reply(statusText(), delayed);
            case "sit" -> {
                if (getEmote() == Emote.SIT) {
                    emote(Emote.NONE, 0);
                    reply(pick("Встаю!", "Отдохнул, можно идти."), delayed);
                } else {
                    setTask(Task.STAY);
                    emote(Emote.SIT, -1);
                    reply(pick("Сажусь. Ух, хорошо!", "Посижу немножко."), delayed);
                }
            }
            case "stand" -> {
                if (isSitting()) emote(Emote.NONE, 0);
                reply(pick("Я на ногах!", "Встал!"), delayed);
            }
            case "sleep" -> { setTask(Task.STAY); emote(Emote.SLEEP, -1); reply(pick("Спокойной ночи... Ззз", "Я вздремну. Разбуди, если что."), delayed); }
            case "dance" -> {
                if (isSitting()) emote(Emote.NONE, 0);
                emote(Emote.DANCE, 120);
                reply(pick("Смотри, как я умею!", "Танцуем!", "Музыку погромче!"), delayed);
            }
            case "wave" -> { emote(Emote.WAVE, 50); reply(pick("Привет-привет!", "*машет рукой*"), delayed); }
            case "jump" -> { emote(Emote.CHEER, 60); reply(pick("Прыг-скок!", "Уиии!"), delayed); }
            default -> { }
        }
    }

    private void startGather(Resource r, String message, boolean delayed) {
        setTask(Task.GATHER);
        resource = r;
        emote(Emote.NOD, 20);
        reply(message, delayed);
    }

    /** Сообщение хозяина в чате — передаём "мозгу" разговоров. */
    public void onChat(String raw, ServerPlayerEntity player) {
        claimOwner(player);
        chat.onMessage(raw, player);
    }

    // ===================== Сохранение =====================

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (ownerUuid != null) nbt.putUuid("FriendOwner", ownerUuid);
        nbt.put("FriendInventory", inventory.toNbtList(getRegistryManager()));
        nbt.putString("OwnerNick", ownerNick);
        nbt.putInt("Friendship", friendship);
        nbt.putInt("StatBlocks", statBlocks);
        nbt.putInt("StatMonsters", statMonsters);
        nbt.putInt("StatAnimals", statAnimals);
        nbt.putInt("StatCrops", statCrops);
        nbt.putInt("StatDeliveries", statDeliveries);
        NbtList likeList = new NbtList();
        for (String s : likes) likeList.add(NbtString.of(s));
        nbt.put("Likes", likeList);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.containsUuid("FriendOwner")) ownerUuid = nbt.getUuid("FriendOwner");
        if (nbt.contains("FriendInventory")) {
            inventory.readNbtList(nbt.getList("FriendInventory", NbtElement.COMPOUND_TYPE), getRegistryManager());
        }
        ownerNick = nbt.getString("OwnerNick");
        if (nbt.contains("Friendship")) friendship = nbt.getInt("Friendship");
        statBlocks = nbt.getInt("StatBlocks");
        statMonsters = nbt.getInt("StatMonsters");
        statAnimals = nbt.getInt("StatAnimals");
        statCrops = nbt.getInt("StatCrops");
        statDeliveries = nbt.getInt("StatDeliveries");
        likes.clear();
        NbtList likeList = nbt.getList("Likes", NbtElement.STRING_TYPE);
        for (int i = 0; i < likeList.size(); i++) likes.add(likeList.getString(i));
    }
}
