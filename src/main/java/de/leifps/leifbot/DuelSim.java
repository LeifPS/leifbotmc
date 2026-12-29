package de.leifps.leifbot;

/**
 * Kleine, schnelle Nachbildung eines Schwert-Duells auf ebenem Boden.
 * Bewegungs-, Schaden- und Rückstoßregeln entsprechen Minecraft 26.2.
 * Kennt keine Minecraft-Klassen und lässt sich deshalb einzeln testen.
 */
public final class DuelSim {
	public static final int HIT_ASAP = 0, HIT_CRIT = 1, HIT_SPRINT = 2, HIT_HOLD = 3;
	/** Eingaben: vorwärts, seitwärts. */
	static final double[][] DIR = {{1, 0}, {1, 1}, {1, -1}, {0, 1}, {0, -1}, {-1, 0}, {0, 0}, {-1, 1}, {-1, -1}};
	public static final int F = 0, FL = 1, FR = 2, L = 3, R = 4, B = 5, NONE = 6;

	private DuelSim() {}

	public static final class Body {
		public double x, y, z, vx, vy, vz, fall, taken;
		public boolean ground = true, sprint;
		public int cool = 20, invul;
		public double lastHurt;

		public void set(Body o) {
			x = o.x; y = o.y; z = o.z; vx = o.vx; vy = o.vy; vz = o.vz; fall = o.fall; taken = o.taken;
			ground = o.ground; sprint = o.sprint; cool = o.cool; invul = o.invul; lastHurt = o.lastHurt;
		}
	}

	public static double reachSq(Body a, Body b) {
		double dx = Math.max(0, Math.abs(a.x - b.x) - 0.3), dz = Math.max(0, Math.abs(a.z - b.z) - 0.3);
		double eye = a.y + 1.62;
		double dy = eye < b.y ? b.y - eye : eye > b.y + 1.8 ? eye - b.y - 1.8 : 0;
		return dx * dx + dy * dy + dz * dz;
	}

	/** Entscheidet nach denselben Regeln im Plan und im echten Kampf, ob jetzt zugeschlagen wird. */
	public static boolean wantsHit(Body a, Body b, int mode, double reach, int minCool) {
		if (mode == HIT_HOLD || a.cool < minCool || reachSq(a, b) > reach * reach) return false;
		if (b.invul > 10) return false;
		return switch (mode) {
			case HIT_CRIT -> !a.ground && a.fall > 0 && !a.sprint;
			case HIT_SPRINT -> a.sprint;
			default -> true;
		};
	}

	/** Vor einem kritischen Treffer muss der Sprint enden, also kurz die Vorwärtstaste loslassen. */
	public static int inputFor(Body a, int dir, int mode, int minCool) {
		if (mode == HIT_CRIT && !a.ground && a.vy < 0.09 && a.cool >= minCool - 2) {
			return switch (dir) { case F -> NONE; case FL -> L; case FR -> R; default -> dir; };
		}
		return dir;
	}

	static void hit(Body a, Body b, double damage, double armor, double tough) {
		double s = Math.min(1, (a.cool + 0.5) / 12.5);
		boolean full = s > 0.9;
		boolean kb = a.sprint && full;
		boolean crit = full && a.fall > 0 && !a.ground && !a.sprint;
		double raw = damage * (0.2 + 0.8 * s * s) * (crit ? 1.5 : 1);
		a.cool = 0;
		if (b.invul > 10) {
			if (raw <= b.lastHurt) return;
			b.taken += reduced(raw - b.lastHurt, armor, tough);
			b.lastHurt = raw;
		} else {
			b.taken += reduced(raw, armor, tough);
			b.lastHurt = raw;
			b.invul = 20;
			knock(a, b, 0.4);
		}
		if (kb) {
			knock(a, b, 0.5);
			a.vx *= 0.6;
			a.vz *= 0.6;
			a.sprint = false;
		}
	}

	public static double reduced(double raw, double armor, double tough) {
		double eff = Math.max(armor / 5, Math.min(20, armor - 4 * raw / (tough + 8)));
		return raw * (1 - eff / 25);
	}

	private static void knock(Body a, Body b, double p) {
		double dx = b.x - a.x, dz = b.z - a.z, l = Math.sqrt(dx * dx + dz * dz);
		if (l < 1e-4) return;
		b.vx = b.vx / 2 + dx / l * p;
		b.vz = b.vz / 2 + dz / l * p;
		if (b.ground) b.vy = Math.min(0.4, b.vy / 2 + p);
	}

	/** Ein Tick Bewegung; Blickrichtung immer zum Gegner. */
	public static void move(Body a, Body b, int dir, boolean jump) {
		double fx = b.x - a.x, fz = b.z - a.z, l = Math.sqrt(fx * fx + fz * fz);
		if (l < 1e-4) { fx = 1; fz = 0; } else { fx /= l; fz /= l; }
		double f = DIR[dir][0], s = DIR[dir][1];
		a.sprint = f > 0;
		if (jump && a.ground) {
			a.vy = 0.42;
			if (a.sprint) { a.vx += fx * 0.2; a.vz += fz * 0.2; }
		}
		double speed = a.ground ? (a.sprint ? 0.13 : 0.1) : (a.sprint ? 0.026 : 0.02);
		double k = f != 0 && s != 0 ? 0.70710678 : 0.98;
		a.vx += (fx * f + fz * s) * k * speed;
		a.vz += (fz * f - fx * s) * k * speed;
		double fr = a.ground ? 0.546 : 0.91;
		a.x += a.vx;
		a.z += a.vz;
		double ny = a.y + a.vy;
		if (ny <= 0) {
			a.y = 0; a.vy = 0; a.ground = true; a.fall = 0;
		} else {
			if (a.vy < 0) a.fall -= a.vy;
			a.y = ny;
			a.ground = false;
		}
		a.vy = (a.vy - 0.08) * 0.98;
		a.vx *= fr;
		a.vz *= fr;
		a.cool++;
		if (a.invul > 0) a.invul--;
	}
}
