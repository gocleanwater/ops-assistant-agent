package com.opsassistant.counting;

/** 버전 비교. 점으로 나눈 조각을 숫자로 비교하고, 숫자가 아닌 조각은 문자열로 비교한다. 없는 조각은 0. */
public final class VersionOrder {

	private VersionOrder() {
	}

	public static int compare(String a, String b) {
		String[] pa = a.split("\\.");
		String[] pb = b.split("\\.");
		int n = Math.max(pa.length, pb.length);
		for (int i = 0; i < n; i++) {
			String x = i < pa.length ? pa[i] : "0";
			String y = i < pb.length ? pb[i] : "0";
			int c = comparePart(x, y);
			if (c != 0) {
				return c;
			}
		}
		return 0;
	}

	private static int comparePart(String x, String y) {
		if (isNumber(x) && isNumber(y)) {
			String nx = stripZeros(x);
			String ny = stripZeros(y);
			if (nx.length() != ny.length()) {
				return Integer.compare(nx.length(), ny.length());
			}
			return Integer.signum(nx.compareTo(ny));
		}
		return Integer.signum(x.compareTo(y));
	}

	private static boolean isNumber(String s) {
		return !s.isEmpty() && s.chars().allMatch(ch -> ch >= '0' && ch <= '9');
	}

	private static String stripZeros(String s) {
		int i = 0;
		while (i < s.length() - 1 && s.charAt(i) == '0') {
			i++;
		}
		return s.substring(i);
	}
}
