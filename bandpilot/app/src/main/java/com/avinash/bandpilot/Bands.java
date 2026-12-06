package com.avinash.bandpilot;

/** Band names and EARFCN ranges (3GPP TS 36.101) for the bands used in India and common elsewhere. */
public final class Bands {
    // LTE band, first DL EARFCN, last DL EARFCN
    private static final int[][] LTE = { {1,0,599},{2,600,1199},{3,1200,1949},{4,1950,2399},{5,2400,2649},{7,2750,3449},{8,3450,3799},{12,5010,5179},
        {13,5180,5279},{17,5730,5849},{20,6150,6449},{25,8040,8689},{26,8690,9039},{28,9210,9659},{38,37750,38249},{39,38250,38649},{40,38650,39649},{41,39650,41589},{66,66436,67335} };

    // NR band, first and last NR-ARFCN (3GPP TS 38.101-1), the ones in use around India first.
    private static final int[][] NR = { {78,620000,653333},{28,151600,160600},{41,499200,537999},{40,460000,480000},{1,422000,434000},{3,361000,376000},{8,185000,192000},{5,173800,178800},{77,620000,680000} };
    static int nrBand(int arfcn) { if (arfcn <= 0 || arfcn == Integer.MAX_VALUE) return -1; for (int[] b : NR) if (arfcn >= b[1] && arfcn <= b[2]) return b[0]; return -1; }

    static int lteBand(int earfcn) { for (int[] b : LTE) if (earfcn >= b[1] && earfcn <= b[2]) return b[0]; return -1; }

    static String name(String rat, int band) {
        if ("NR".equals(rat)) switch (band) { case 78: return "3500 MHz"; case 28: return "700 MHz"; case 8: return "900 MHz"; case 1: return "2100 MHz"; case 3: return "1800 MHz"; case 40: return "2300 MHz"; case 41: return "2500 MHz"; case 77: return "3700 MHz"; default: return ""; }
        switch (band) { case 1: return "2100 MHz"; case 3: return "1800 MHz"; case 5: return "850 MHz"; case 8: return "900 MHz"; case 28: return "700 MHz"; case 40: return "2300 MHz TDD"; case 41: return "2500 MHz TDD"; case 7: return "2600 MHz"; case 20: return "800 MHz"; default: return ""; }
    }
}
