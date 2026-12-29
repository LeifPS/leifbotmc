package de.leifps.leifbot;

import de.leifps.leifbot.DuelSim.Body;

/** Probiert in jedem Tick alle kurzen Zugfolgen gegen das passendste Gegnermodell durch. */
public final class Planner {
	/** Gegnermodelle: Richtung, springt, Schlagart. */
	private static final int[][] FOE = {
		{DuelSim.F, 1, DuelSim.HIT_CRIT}, {DuelSim.F, 0, DuelSim.HIT_ASAP}, {DuelSim.FL, 1, DuelSim.HIT_CRIT},
		{DuelSim.FR, 1, DuelSim.HIT_CRIT}, {DuelSim.FL, 0, DuelSim.HIT_ASAP}, {DuelSim.FR, 0, DuelSim.HIT_ASAP},
		{DuelSim.B, 0, DuelSim.HIT_ASAP}, {DuelSim.NONE, 0, DuelSim.HIT_ASAP}
	};
	private static final int DIRS = 9;

	private final Tuning t;
	private final double[] err = new double[FOE.length];
	private final Body a = new Body(), b = new Body(), lastFoe = new Body(), lastMe = new Body();
	private boolean hasLast;
	public int dir = DuelSim.F, mode = DuelSim.HIT_CRIT;
	public boolean jump;
	/** 0 = normal, 1 = lange kein Treffer mehr: dann zählt eigener Schaden kaum und Abstand halten lohnt sich nicht. */
	public double impatience;
	private double fear, ideal, distW;
	public double damage = 7, armor = 20, tough = 8;

	public Planner(Tuning t) { this.t = t; }

	/** Vergleicht die Vorhersagen des letzten Ticks mit dem, was der Gegner wirklich getan hat. */
	private void observe(Body me, Body foe) {
		if (hasLast) {
			for (int i = 0; i < FOE.length; i++) {
				a.set(lastFoe);
				DuelSim.move(a, lastMe, DuelSim.inputFor(a, FOE[i][0], FOE[i][2], 12), FOE[i][1] == 1);
				double dx = a.x - foe.x, dy = a.y - foe.y, dz = a.z - foe.z;
				err[i] = err[i] * 0.85 + Math.min(0.25, Math.sqrt(dx * dx + dy * dy + dz * dz));
			}
		}
		lastFoe.set(foe);
		lastMe.set(me);
		hasLast = true;
	}

	public void plan(Body me, Body foe, double myHp, double foeHp) {
		observe(me, foe);
		fear = t.fear * (1 - 0.8 * impatience);
		ideal = t.idealDist - 1.2 * impatience;
		distW = t.distWeight * (1 + 2 * impatience);
		int m1 = 0;
		for (int i = 1; i < FOE.length; i++) if (err[i] < err[m1]) m1 = i;
		int m2 = m1 == 0 ? 1 : 0;
		for (int i = 0; i < FOE.length; i++) if (i != m1 && err[i] < err[m2]) m2 = i;
		double best = -1e9;
		int bd = dir, bm = mode;
		boolean bj = false;
		for (int m = 0; m < 3; m++)
			for (int d1 = 0; d1 < DIRS; d1++)
				for (int j1 = 0; j1 < (me.ground ? 2 : 1); j1++)
					for (int d2 = 0; d2 < 7; d2++)
						for (int j2 = 0; j2 < 2; j2++) {
							double v = roll(me, foe, d1, j1 == 1, d2, j2 == 1, m, FOE[m1], myHp, foeHp);
							if (v + 0.4 < best) continue;
							v = 0.65 * v + 0.35 * roll(me, foe, d1, j1 == 1, d2, j2 == 1, m, FOE[m2], myHp, foeHp);
							if (d1 == dir) v += 0.01;
							if (v > best) { best = v; bd = d1; bj = j1 == 1; bm = m; }
						}
		dir = bd;
		jump = bj;
		mode = bm;
	}

	private double roll(Body me, Body foe, int d1, boolean j1, int d2, boolean j2, int m, int[] model, double myHp, double foeHp) {
		a.set(me);
		b.set(foe);
		a.taken = b.taken = 0;
		double w = 1, val = 0, ta = 0, tb = 0;
		for (int i = 0; i < t.horizon; i++) {
			// Der erste Schlag dieses Ticks ist schon ausgeführt, deshalb zuerst bewegen.
			if (i > 0 && DuelSim.wantsHit(a, b, m, t.reach, t.minCool)) DuelSim.hit(a, b, damage, armor, tough);
			boolean first = i < t.split;
			DuelSim.move(a, b, DuelSim.inputFor(a, first ? d1 : d2, m, t.minCool), first ? j1 : j2);
			if (DuelSim.wantsHit(b, a, model[2], 3.0, 12)) DuelSim.hit(b, a, damage, armor, tough);
			double dist = Math.abs(a.x - b.x) + Math.abs(a.z - b.z);
			DuelSim.move(b, a, DuelSim.inputFor(b, model[0], model[2], 12), model[1] == 1 && dist < 5);
			val += w * ((b.taken - tb) - fear * (a.taken - ta));
			tb = b.taken;
			ta = a.taken;
			if (tb >= foeHp) return val + w * 5;
			if (ta >= myHp) return val - w * 5;
			w *= t.discount;
		}
		double dx = a.x - b.x, dz = a.z - b.z;
		double dist = Math.sqrt(dx * dx + dz * dz);
		return val + t.charge * (Math.min(a.cool, 12) - Math.min(b.cool, 12)) / 12.0 - distW * Math.abs(dist - ideal);
	}
}
