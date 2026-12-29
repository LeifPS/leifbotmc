package de.leifps.leifbot;

import com.google.gson.Gson;
import java.io.FileWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Nur für Entwicklung: lässt viele Duelle gleichzeitig laufen und schreibt jedes Ergebnis mit.
 * Aktiv mit -Dleifbot.arena=datei.json, sonst wird diese Klasse nie benutzt.
 */
final class ArenaRunner {
	/** Aufbau der JSON-Datei. In Befehlen stehen {n} Gegner, {t} LeifBot, {x} {y} {z} Startplatz. */
	static final class Config {
		String label = "test", out = "results.csv";
		int arenas = 16, fights = 100, timeout = 1800, settle = 20, minWarmup = 65;
		double gap = 10;
		List<String> setup = List.of(), spawn = List.of(), fight = List.of(), cleanup = List.of();
		/** true: Gegner ist kein Spieler, sondern ein Wesen in der Nähe des Startplatzes. */
		boolean mob;
		/** Fester Name, falls der fremde Bot sich nicht benennen lässt. */
		String name;
		/** true: statt eines fremden Bots kämpft LeifBot gegen einen zweiten LeifBot. */
		boolean mirror;
		/** Spielstufe von LeifBot; Standard ist „stark“. */
		int delay = 0;
		float noise = 0.6F;
		/** true: Kontrolltest, der fremde Bot kämpft gegen sich selbst. */
		boolean control;
		/** true: Der Gegner lässt sich nicht umrüsten, also bekommt LeifBot genau seine Ausrüstung. */
		boolean copyGear;
		/** true: Kampf verwerfen, wenn der Gegner gar nicht erst losläuft (Startfehler seines Mods). */
		boolean mustMove;
		List<Map<String, Double>> tunings = List.of(Map.of());
	}

	private static final class Arena {
		int id, state, timer, round;
		LeifBotPlayer leif;
		LivingEntity bot, foe;
		Vec3 a, b;
		String foeName, botName;
		int tuning;
		float botHp, foeHp;
		double dealt, taken;
		boolean botDead, foeDead;
		final Audit ab = new Audit(), af = new Audit();
	}

	/** Misst beide Kämpfer mit denselben Mitteln von außen, damit Regelverstöße auffallen. */
	private static final class Audit {
		double x, z, topSpeed, reach, kb, kbx, kbz;
		float yaw, turn;
		int last = -99, minGap = 999, hits, weak, far, kbLeft, kbN, hurtAt = -99;
		final java.util.TreeMap<String, Integer> other = new java.util.TreeMap<>();

		void reset(LivingEntity e) { x = e.getX(); z = e.getZ(); yaw = e.getYRot(); last = hurtAt = -99; kbLeft = 0; }

		void step(LivingEntity e, int now) {
			double d = Math.hypot(e.getX() - x, e.getZ() - z);
			if (now - hurtAt > 12) topSpeed = Math.max(topSpeed, d);
			turn = Math.max(turn, Math.abs(net.minecraft.util.Mth.wrapDegrees(e.getYRot() - yaw)));
			if (kbLeft > 0 && --kbLeft == 0) { kb += Math.hypot(e.getX() - kbx, e.getZ() - kbz); kbN++; }
			x = e.getX(); z = e.getZ(); yaw = e.getYRot();
		}

		void dealt(LivingEntity e, LivingEntity o, float raw, int now) {
			hits++;
			if (raw < 6) weak++;
			minGap = Math.min(minGap, now - last);
			last = now;
			double r = Math.sqrt(o.getBoundingBox().distanceToSqr(e.getEyePosition()));
			reach = Math.max(reach, r);
			if (r > 3.0001) far++;
		}

		void got(LivingEntity e, int now) { hurtAt = now; if (kbLeft == 0) { kbLeft = 5; kbx = e.getX(); kbz = e.getZ(); } }

		public String toString() {
			return String.format("Tempo ohne Rueckstoss max %.3f B/Tick, Reichweite max %.3f (%d ueber 3.0), Schlagabstand min %d Ticks, schwache Treffer %d/%d, Versatz nach Treffer %.2f, Drehung max %.0f Grad, anderer Schaden %s", topSpeed, reach, far, minGap, weak, hits, kb / Math.max(1, kbN), turn, other);
		}
	}

	private final Config cfg;
	private final Audit sumB = new Audit(), sumF = new Audit();
	private final List<Arena> arenas = new ArrayList<>();
	private int started, done, wins, losses, draws, bad, clock;
	private FileWriter out;

	private ArenaRunner(Config cfg) { this.cfg = cfg; }

	static void start(String file) {
		try {
			ArenaRunner r = new ArenaRunner(new Gson().fromJson(Files.readString(Path.of(file)), Config.class));
			r.out = new FileWriter(r.cfg.out, true);
			ServerTickEvents.END_SERVER_TICK.register(r::tick);
			net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, src, raw) -> {
				r.damaged(e, src, raw);
				return true;
			});
			net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> {
				for (Arena a : r.arenas) { if (e == a.bot) a.botDead = true; if (e == a.foe) a.foeDead = true; }
			});
		} catch (Exception e) { throw new RuntimeException(e); }
	}

	private void damaged(LivingEntity e, net.minecraft.world.damagesource.DamageSource src, float raw) {
		for (Arena a : arenas) {
			if (a.state != 3 || e != a.bot && e != a.foe || cfg.timeout - a.timer <= 2 || e.invulnerableTime > 10) continue;
			LivingEntity o = e == a.bot ? a.foe : a.bot;
			Audit victim = e == a.bot ? a.ab : a.af, hitter = e == a.bot ? a.af : a.ab;
			if (src.getEntity() == o) { hitter.dealt(o, e, raw, clock); victim.got(e, clock); }
			else victim.other.merge(src.getMsgId() + (src.getEntity() == null ? "" : "/" + src.getEntity().getPlainTextName()), 1, Integer::sum);
		}
	}

	private void run(MinecraftServer s, List<String> cmds, Arena a) {
		for (String c : cmds) {
			if (a != null) c = c.replace("{n}", a.foeName).replace("{t}", a.botName)
				.replace("{x}", "" + a.b.x).replace("{y}", "" + (int) a.b.y).replace("{z}", "" + a.b.z);
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), c);
		}
	}

	private void tick(MinecraftServer s) {
		clock++;
		if (clock < 40) return;
		if (clock == 40) {
			run(s, cfg.setup, null);
			for (int i = 0; i < cfg.arenas; i++) {
				Arena a = new Arena();
				a.id = i;
				a.timer = i * 3;
				arenas.add(a);
			}
		}
		for (Arena a : arenas) step(s, a);
		if (done >= cfg.fights) {
			System.out.printf("ARENA ENDE %s: %d Siege, %d Niederlagen, %d Unentschieden, %d ungueltig, %.1f ms/Tick%n", cfg.label, wins, losses, draws, bad, s.getAverageTickTimeNanos() / 1e6);
			for (int i = 0; i < 2; i++) {
				Audit t = i == 0 ? sumB : sumF;
				for (Arena a : arenas) {
					Audit q = i == 0 ? a.ab : a.af;
					t.topSpeed = Math.max(t.topSpeed, q.topSpeed); t.reach = Math.max(t.reach, q.reach); t.minGap = Math.min(t.minGap, q.minGap); t.far += q.far; t.weak += q.weak;
					t.kb += q.kb; t.kbN += q.kbN; t.turn = Math.max(t.turn, q.turn); t.hits += q.hits;
					q.other.forEach((k, v) -> t.other.merge(k, v, Integer::sum));
				}
				System.out.println("ARENA ENDE Messung " + (i == 0 ? "LeifBot: " : "Gegner:  ") + t);
			}
			try { out.close(); } catch (Exception e) { throw new RuntimeException(e); }
			cfg.fights = Integer.MAX_VALUE;
			arenas.clear();
			s.halt(false);
		}
	}

	private void step(MinecraftServer s, Arena a) {
		ServerLevel w = s.overworld();
		if (a.timer > 0) { a.timer--; if (a.state != 3) return; }
		switch (a.state) {
			case 0 -> {
				if (started >= cfg.fights + bad) return;
				a.tuning = started % cfg.tunings.size();
				a.round = started++;
				double x = (a.id % 8) * 160 + 0.5, z = (a.id / 8) * 160 + 0.5;
				boolean flip = a.round / cfg.tunings.size() % 2 == 1;
				Vec3 p = new Vec3(x - cfg.gap / 2, -60, z), q = new Vec3(x + cfg.gap / 2, -60, z);
				a.a = flip ? q : p;
				a.b = flip ? p : q;
				a.foeName = cfg.name != null ? cfg.name : "zqGegner" + a.id + "x" + a.round % 1000;
				a.botName = "zqLeif" + a.id + "x" + a.round % 1000;
				a.bot = a.leif = cfg.control ? null : LeifBotPlayer.spawn(s, w, a.botName, a.a);
				if (cfg.control) { swap(a); run(s, cfg.spawn, a); swap(a); }
				a.foe = null;
				a.timer = cfg.settle;
				a.state = 1;
				if (cfg.mirror) a.foe = LeifBotPlayer.spawn(s, w, a.foeName, a.b);
				else run(s, cfg.spawn, a);
			}
			case 1 -> {
				if (a.foe == null) a.foe = find(s, w, a);
				if (cfg.control) { swap(a); a.bot = find(s, w, a); swap(a); }
				if (a.foe == null || a.bot == null) {
					System.out.println("ARENA Gegner fehlt: " + a.foeName);
					bad++;
					finish(s, a);
					return;
				}
				// Direkt nach dem Beitreten sind Spieler 60 Ticks unverwundbar.
				a.timer = Math.max(0, cfg.minWarmup - cfg.settle);
				a.state = 2;
			}
			case 2 -> {
				if (!a.foe.isAlive() || a.foe.isRemoved() || !a.bot.isAlive()) { bad++; finish(s, a); return; }
				for (LivingEntity e : new LivingEntity[] {a.bot, a.foe}) {
					if (!cfg.copyGear || e == a.bot) LeifBotMod.kit(e);
					if (cfg.copyGear && e == a.bot) for (net.minecraft.world.entity.EquipmentSlot q : net.minecraft.world.entity.EquipmentSlot.values())
						if (!a.foe.getItemBySlot(q).isEmpty()) e.setItemSlot(q, a.foe.getItemBySlot(q).copy());
					e.removeAllEffects();
					e.setAbsorptionAmount(0);
					e.setHealth(20);
					e.setDeltaMovement(Vec3.ZERO);
					Vec3 pos = e == a.bot ? a.a : a.b;
					e.teleportTo(pos.x, pos.y, pos.z);
					if (e instanceof Player p) { p.getFoodData().setFoodLevel(20); p.getFoodData().setSaturation(5); }
				}
				Tuning t = new Tuning();
				cfg.tunings.get(a.tuning).forEach(t::set);
				if (cfg.control) { swap(a); run(s, cfg.fight, a); swap(a); }
				else { a.leif.brain.reactionDelay = cfg.delay; a.leif.brain.aimNoise = cfg.noise; a.leif.brain.use(t); a.leif.brain.fight(a.foe); }
				if (cfg.mirror) ((LeifBotPlayer) a.foe).brain.fight(a.bot);
				else run(s, cfg.fight, a);
				a.botHp = a.foeHp = 20;
				a.dealt = a.taken = 0;
				a.botDead = a.foeDead = false;
				a.timer = cfg.timeout;
				a.ab.reset(a.bot);
				a.af.reset(a.foe);
				a.state = 3;
			}
			case 3 -> {
				float bh = a.bot.isAlive() && !a.botDead ? a.bot.getHealth() : 0, fh = a.foe.isAlive() && !a.foeDead ? a.foe.getHealth() : 0;
				if (cfg.timeout - a.timer > 2) { a.ab.step(a.bot, clock); a.af.step(a.foe, clock); }
				else { a.ab.reset(a.bot); a.af.reset(a.foe); }
				if (cfg.mustMove && cfg.timeout - a.timer == 14 && a.foe.position().distanceTo(a.b) < 0.3) { bad++; finish(s, a); return; }
				// Manche Übungsbots sterben nie, sondern springen beim K. o. auf volles Leben zurück.
				if (fh - a.foeHp > 10) { fh = 0; a.foeDead = true; }
				if (bh - a.botHp > 10) { bh = 0; a.botDead = true; }
				if (bh < a.botHp) a.taken += a.botHp - bh;
				if (fh < a.foeHp) a.dealt += a.foeHp - fh;
				a.botHp = bh;
				a.foeHp = fh;
				if (bh > 0 && fh > 0 && a.timer > 0) return;
				// Verschwindet der Gegner mit Restleben, ist der Kampf ungültig statt gewonnen.
				if (fh == 0 && !a.foeDead) { bad++; finish(s, a); return; }
				String r = bh > 0 && fh > 0 || bh == fh ? "draw" : bh > 0 ? "win" : "loss";
				if (r.equals("win")) wins++; else if (r.equals("loss")) losses++; else draws++;
				done++;
				try {
					out.write(String.format(java.util.Locale.ROOT, "%s,%d,%s,%d,%.1f,%.1f,%.1f,%.1f,%d,%d,%d%n", cfg.label, a.tuning, r, cfg.timeout - a.timer, bh, fh,
						a.dealt, a.taken, a.leif == null ? 0 : a.leif.brain.swings, a.leif == null ? 0 : a.leif.brain.hits, a.leif == null ? 0 : a.leif.brain.crits));
					out.flush();
				} catch (Exception e) { throw new RuntimeException(e); }
				if (done % 25 == 0) System.out.printf("ARENA %s %d: %d S %d N %d U, %.1f ms/Tick%n", cfg.label, done, wins, losses, draws, s.getAverageTickTimeNanos() / 1e6);
				finish(s, a);
			}
			case 4 -> {
				for (LivingEntity e : w.getEntitiesOfClass(LivingEntity.class, area(a))) if (!(e instanceof Player)) e.discard();
				w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area(a)).forEach(net.minecraft.world.entity.Entity::discard);
				w.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, area(a)).forEach(net.minecraft.world.entity.Entity::discard);
				a.state = 0;
				a.timer = 5;
			}
			default -> throw new IllegalStateException();
		}
	}

	/** Vertauscht Namen und Plätze, damit dieselben Befehle auch für den zweiten Bot gelten. */
	private static void swap(Arena a) {
		String n = a.foeName; a.foeName = a.botName; a.botName = n;
		Vec3 p = a.a; a.a = a.b; a.b = p;
	}

	private static AABB area(Arena a) { return new AABB(a.a, a.b).inflate(70, 30, 70); }

	private LivingEntity find(MinecraftServer s, ServerLevel w, Arena a) {
		if (!cfg.mob) return s.getPlayerList().getPlayerByName(a.foeName);
		return w.getEntitiesOfClass(LivingEntity.class, new AABB(a.b, a.b).inflate(6, 4, 6), e -> e != a.bot && !(e instanceof ArmorStand)).stream()
			.min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(a.b))).orElse(null);
	}

	private void finish(MinecraftServer s, Arena a) {
		if (cfg.control) { swap(a); run(s, cfg.cleanup, a); swap(a); }
		else if (a.leif.isAlive()) a.leif.leave();
		if (a.foe instanceof LeifBotPlayer f) { if (f.isAlive()) f.leave(); } else run(s, cfg.cleanup, a);
		a.timer = 30;
		a.state = 4;
	}
}
