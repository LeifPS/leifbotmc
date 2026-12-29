package de.leifps.leifbot;

import de.leifps.leifbot.DuelSim.Body;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Sinne und Hände des Bots. Er nutzt nur, was auch ein Spieler sieht (Position, Sprint, Armschwung),
 * dreht den Blick mit begrenzter Geschwindigkeit und trifft nur, wenn das Fadenkreuz auf dem Gegner liegt.
 */
public final class Brain {
	static final float MAX_TURN = 40;

	private final LeifBotPlayer bot;
	public Tuning tuning = new Tuning();
	private Planner planner = new Planner(tuning);
	public float aimNoise = 0.6F;
	public int reactionDelay;
	private LivingEntity target;
	private Vec3 foePos;
	private double foeVy, foeFall;
	private int foeCool = 20, foeInvul, lastSwing;
	private boolean foeSwinging;
	private final Body me = new Body(), foe = new Body();
	private final Body[] history = new Body[16];
	private int seen;
	/** Ticks seit dem letzten Treffer von einer der beiden Seiten. */
	private int quiet;
	private float lastHealth;
	public int hits, crits, swings;

	Brain(LeifBotPlayer bot) {
		this.bot = bot;
		for (int i = 0; i < history.length; i++) history[i] = new Body();
	}

	public void use(Tuning t) { tuning = t; planner = new Planner(t); }

	public LivingEntity target() { return target; }

	public void fight(LivingEntity t) {
		target = t;
		foePos = null;
		seen = 0;
		foeCool = 20;
		quiet = 0;
		planner = new Planner(tuning);
	}

	private void input(int dir, boolean jump) {
		double f = DuelSim.DIR[dir][0], s = DuelSim.DIR[dir][1];
		// applyInput() des Servers multipliziert danach mit 0.98, genau wie beim Client.
		double k = f != 0 && s != 0 ? 0.70710678 / 0.98 : 1;
		bot.zza = (float) (f * k);
		bot.xxa = (float) (s * k);
		bot.setSprinting(f > 0 && bot.getFoodData().getFoodLevel() > 6 && !(bot.horizontalCollision && !bot.minorHorizontalCollision));
		bot.setJumping(jump);
	}

	void tick() {
		quiet++;
		if (bot.getHealth() < lastHealth) quiet = 0;
		lastHealth = bot.getHealth();
		if (target != null && (!target.isAlive() || target.isRemoved() || target.level() != bot.level())) target = null;
		if (target == null) {
			input(DuelSim.NONE, false);
			return;
		}
		look();
		Vec3 p = bot.position();
		double dist = Math.hypot(foe.x - p.x, foe.z - p.z);
		me.x = p.x; me.z = p.z;
		me.vx = bot.getDeltaMovement().x; me.vy = bot.getDeltaMovement().y; me.vz = bot.getDeltaMovement().z;
		me.ground = bot.onGround(); me.fall = bot.fallDistance; me.sprint = bot.isSprinting();
		me.cool = bot.attackCharge(); me.invul = bot.invulnerableTime;
		double floor = Math.min(me.ground ? p.y : Math.floor(p.y), foe.ground ? foePos.y : Math.floor(foePos.y));
		me.y = p.y - floor;
		Body f = history[Math.max(0, seen - 1 - reactionDelay) % history.length];
		foe.set(f);
		foe.y -= floor;
		aim();
		if (dist < 7 && !bot.isInWater()) {
			planner.damage = bot.getAttributeValue(Attributes.ATTACK_DAMAGE);
			planner.armor = target.getArmorValue();
			planner.tough = target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
			if (DuelSim.wantsHit(me, foe, planner.mode, tuning.reach, tuning.minCool)) strike();
			me.vx = bot.getDeltaMovement().x; me.vz = bot.getDeltaMovement().z;
			me.sprint = bot.isSprinting(); me.cool = bot.attackCharge();
			foe.invul = foeInvul;
			planner.impatience = Mth.clamp((quiet - 60) / 100.0, 0, 1);
			planner.plan(me, foe, bot.getHealth(), target.getHealth());
			int d = DuelSim.inputFor(me, planner.dir, planner.mode, tuning.minCool);
			input(d, planner.jump || bot.horizontalCollision && bot.onGround());
		} else {
			input(DuelSim.F, bot.onGround() && dist > 9 || bot.horizontalCollision || bot.isInWater());
		}
	}

	/** Beobachtet den Gegner so, wie es ein Client könnte. */
	private void look() {
		Vec3 now = target.position();
		if (foePos == null) foePos = now;
		Vec3 d = now.subtract(foePos);
		foePos = now;
		boolean ground = target.onGround();
		if (ground) foeFall = 0; else if (d.y < 0) foeFall -= d.y;
		foeVy = ground ? -0.0784 : (d.y - 0.08) * 0.98;
		foeCool++;
		if (foeInvul > 0) foeInvul--;
		if (target.swinging && (!foeSwinging || target.swingTime < lastSwing)) foeCool = 1;
		foeSwinging = target.swinging;
		lastSwing = target.swingTime;
		Body h = history[seen % history.length];
		double fr = ground ? 0.546 : 0.91;
		h.x = now.x; h.y = now.y; h.z = now.z;
		h.vx = d.x * fr; h.vz = d.z * fr; h.vy = foeVy;
		h.ground = ground; h.fall = foeFall; h.sprint = target.isSprinting(); h.cool = foeCool; h.invul = foeInvul;
		foe.x = now.x; foe.z = now.z; foe.ground = ground;
		seen++;
	}

	private void aim() {
		Vec3 eye = bot.getEyePosition();
		AABB box = target.getBoundingBox();
		double ty = Mth.clamp(eye.y, box.minY + 0.2, box.maxY - 0.2);
		double dx = target.getX() - eye.x, dy = ty - eye.y, dz = target.getZ() - eye.z;
		float yaw = (float) (Mth.atan2(dz, dx) * 180 / Math.PI) - 90;
		float pitch = (float) -(Mth.atan2(dy, Math.hypot(dx, dz)) * 180 / Math.PI);
		yaw += (float) bot.getRandom().nextGaussian() * aimNoise;
		pitch += (float) bot.getRandom().nextGaussian() * aimNoise;
		float ny = bot.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - bot.getYRot()), -MAX_TURN, MAX_TURN);
		bot.setYRot(ny);
		bot.setYHeadRot(ny);
		bot.setXRot(Mth.clamp(bot.getXRot() + Mth.clamp(pitch - bot.getXRot(), -MAX_TURN, MAX_TURN), -90, 90));
	}

	/** Linksklick: Es zählt nur, was in Reichweite unter dem Fadenkreuz liegt. */
	private void strike() {
		Vec3 eye = bot.getEyePosition();
		double range = bot.entityInteractionRange();
		Vec3 end = eye.add(bot.getViewVector(1).scale(range));
		AABB box = target.getBoundingBox();
		boolean onTarget = box.contains(eye) || box.clip(eye, end).isPresent();
		if (!onTarget) return;
		Vec3 point = box.contains(eye) ? eye : box.clip(eye, end).get();
		HitResult wall = bot.level().clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, (Entity) bot));
		if (wall.getType() != HitResult.Type.MISS) return;
		swings++;
		boolean crit = bot.fallDistance > 0 && !bot.onGround() && !bot.isSprinting();
		float before = target.getHealth();
		bot.attack(target);
		bot.swing(InteractionHand.MAIN_HAND);
		if (target.getHealth() < before) { hits++; if (crit) crits++; foeInvul = 20; quiet = 0; }
	}
}
