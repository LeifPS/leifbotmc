package de.leifps.leifbot;

/** Stellschrauben des Gehirns. Die Standardwerte stammen aus automatischen Testkämpfen. */
public final class Tuning implements Cloneable {
	/** Gewicht des eingesteckten Schadens gegenüber dem ausgeteilten. */
	public double fear = 1.0;
	public double discount = 0.97;
	/** Vorteil durch eine weiter aufgeladene Waffe am Planende. */
	public double charge = 0.6;
	public double distWeight = 0.25;
	public double idealDist = 2.9;
	public int horizon = 16;
	public int split = 3;
	public int minCool = 12;
	/** Etwas unter 3.0, damit Rundungsfehler nicht zu Luftschlägen führen. */
	public double reach = 2.97;

	public static final String[] KEYS = {"fear", "discount", "charge", "distWeight", "idealDist", "horizon", "split", "minCool", "reach"};

	public void set(String key, double v) {
		switch (key) {
			case "fear" -> fear = v;
			case "discount" -> discount = v;
			case "charge" -> charge = v;
			case "distWeight" -> distWeight = v;
			case "idealDist" -> idealDist = v;
			case "horizon" -> horizon = (int) v;
			case "split" -> split = (int) v;
			case "minCool" -> minCool = (int) v;
			case "reach" -> reach = Math.min(3.0, v);
			default -> throw new IllegalArgumentException(key);
		}
	}

	@Override
	public Tuning clone() {
		try { return (Tuning) super.clone(); } catch (CloneNotSupportedException e) { throw new AssertionError(e); }
	}
}
