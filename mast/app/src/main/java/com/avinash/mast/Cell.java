package com.avinash.mast;

import android.content.Context;
import android.telephony.*;
import java.util.List;

/** What the phone is connected to right now, on the data SIM. */
public final class Cell {
    String rat = "-";          // LTE / NR / ...
    int band = -1;             // e.g. 1, 3, 40, or NR 78
    int channel = -1;          // EARFCN or NR-ARFCN
    int pci = -1;
    int rsrp = Integer.MAX_VALUE, rsrq = Integer.MAX_VALUE, snr = Integer.MAX_VALUE;
    int bwKhz = -1;
    /** Set from the phone's live display info: true while Airtel has the 5G (NSA) leg attached. */
    static volatile boolean live5g;
    String nrState = "";       // e.g. "5G NSA" when LTE anchor + NR
    int nrBand = -1, nrRsrp = Integer.MAX_VALUE;   // the 5G cell alongside an LTE anchor

    static TelephonyManager data(Context c) {
        TelephonyManager tm = c.getSystemService(TelephonyManager.class);
        int sub = SubscriptionManager.getDefaultDataSubscriptionId();
        return sub == SubscriptionManager.INVALID_SUBSCRIPTION_ID ? tm : tm.createForSubscriptionId(sub);
    }

    @SuppressWarnings("MissingPermission")
    static Cell read(Context c) {
        Cell r = new Cell();
        try {
            List<CellInfo> all = data(c).getAllCellInfo();
            if (all == null) return r;
            for (CellInfo ci : all) {
                if (!ci.isRegistered()) continue;
                if (ci instanceof CellInfoLte) {
                    CellIdentityLte id = ((CellInfoLte) ci).getCellIdentity(); CellSignalStrengthLte s = ((CellInfoLte) ci).getCellSignalStrength();
                    { r.rat = "LTE"; r.channel = id.getEarfcn(); r.pci = id.getPci(); r.bwKhz = id.getBandwidth();
                        int[] b = android.os.Build.VERSION.SDK_INT >= 30 ? id.getBands() : null; r.band = b != null && b.length > 0 ? b[0] : Bands.lteBand(id.getEarfcn());
                        r.rsrp = s.getRsrp(); r.rsrq = s.getRsrq(); r.snr = s.getRssnr(); }
                } else if (ci instanceof CellInfoNr) {
                    // On 5G NSA the NR cell often comes with junk identity; take the band from its channel number instead.
                    CellIdentityNr id = (CellIdentityNr) ((CellInfoNr) ci).getCellIdentity(); CellSignalStrengthNr s = (CellSignalStrengthNr) ((CellInfoNr) ci).getCellSignalStrength();
                    int nb = Bands.nrBand(id.getNrarfcn());
                    if (nb > 0) { r.nrBand = nb; r.nrRsrp = s.getSsRsrp(); }
                    if (r.band <= 0 && nb > 0) { r.rat = "NR"; r.band = nb; r.channel = id.getNrarfcn(); r.pci = id.getPci(); r.rsrp = s.getSsRsrp(); r.rsrq = s.getSsRsrq(); r.snr = s.getSsSinr(); }
                }
            }
            // getAllCellInfo is cached and often stale (it pins at -44 dBm); the live readings come from getSignalStrength.
            android.telephony.SignalStrength live = data(c).getSignalStrength();
            if (live != null) for (android.telephony.CellSignalStrength cs : live.getCellSignalStrengths()) {
                if (cs instanceof CellSignalStrengthLte && "LTE".equals(r.rat)) { CellSignalStrengthLte l = (CellSignalStrengthLte) cs; if (ok(l.getRsrp())) { r.rsrp = l.getRsrp(); r.rsrq = l.getRsrq(); r.snr = l.getRssnr(); } }
                else if (cs instanceof CellSignalStrengthNr) { CellSignalStrengthNr n = (CellSignalStrengthNr) cs; if (ok(n.getSsRsrp())) { r.nrRsrp = n.getSsRsrp(); if ("NR".equals(r.rat)) { r.rsrp = n.getSsRsrp(); r.rsrq = n.getSsRsrq(); r.snr = n.getSsSinr(); } } }
            }
            ServiceState ss = data(c).getServiceState();
            if (live5g || (ss != null && ss.toString().contains("nrState=CONNECTED"))) r.nrState = "5G NSA";
            if ("LTE".equals(r.rat) && r.nrBand > 0 && r.nrState.isEmpty()) r.nrState = "5G nearby";
        } catch (Exception ignored) { }
        return r;
    }

    private static boolean ok(int x) { return x != Integer.MAX_VALUE && x != CellInfo.UNAVAILABLE; }
    static String v(int x, String unit) { return x == Integer.MAX_VALUE || x == CellInfo.UNAVAILABLE ? "–" : x + unit; }
    String bandName() { return band <= 0 ? "?" : ("NR".equals(rat) ? "n" + band : "B" + band) + " " + Bands.name(rat, band); }
    /** Short key used to group results per band, e.g. "B3" or "B1+n78". */
    String bandKey() { if (band <= 0) return "?"; String k = ("NR".equals(rat) ? "n" : "B") + band; return "5G NSA".equals(nrState) && nrBand > 0 ? k + "+n" + nrBand : k; }
}
