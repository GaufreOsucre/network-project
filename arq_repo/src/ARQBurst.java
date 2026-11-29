import java.util.Locale;

/**
 * Batch driver for the ARQ simulator over a bursty (Gilbert) channel.
 * Re-implements the main loop of the course's ARQ.class (decompiled logic) but
 * plugs in BurstyNetwork, and runs several independent replications in one JVM.
 *
 * usage: java ARQBurst PROTO N prop rate numpkt pktsize p L ackMode runs seed0
 *   PROTO   SAW | GBN | SR        N        window size (ignored for SAW)
 *   prop    propagation delay (ms)   rate  bytes/s   numpkt  packets   pktsize bytes
 *   p       average loss probability (loss intensity)
 *   L       mean burst length in packets (0 = independent losses, baseline)
 *   ackMode 0 = ACKs never lost, 1 = ACKs go through the same bursty channel
 *   runs    number of replications        seed0  first seed (run i uses seed0+i)
 * output: CSV rows, one per run
 */
public class ARQBurst {
    static final long MAX_TICKS = 20_000_000L; // safety net: the course's GBN can livelock; such runs are flagged time=-1 (censored)

    public static void main(String[] a) {
        if (a.length != 11) {
            System.err.println("usage: java ARQBurst PROTO N prop rate numpkt pktsize p L ackMode runs seed0");
            System.exit(1);
        }
        String proto = a[0];
        int N = Integer.parseInt(a[1]), prop = Integer.parseInt(a[2]), rate = Integer.parseInt(a[3]);
        int numpkt = Integer.parseInt(a[4]), pktsize = Integer.parseInt(a[5]);
        double p = Double.parseDouble(a[6]), L = Double.parseDouble(a[7]);
        boolean ackB = Integer.parseInt(a[8]) == 1;
        int runs = Integer.parseInt(a[9]); long seed0 = Long.parseLong(a[10]);
        for (int i = 0; i < runs; i++) {
            double[] s = run(proto, N, prop, rate, numpkt, pktsize, p, L, ackB, seed0 + i);
            System.out.printf(Locale.ROOT, "%s,%d,%d,%d,%d,%d,%.5f,%.3f,%d,%d,%d,%.0f,%.0f,%.0f,%.0f,%.0f,%.0f,%.5f,%.3f%n",
                proto, N, prop, rate, numpkt, pktsize, p, L, ackB ? 1 : 0, i, seed0 + i,
                s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7]);
        }
    }

    /** returns {time, dropped, ctrlSent, ctrlRcvd, dataSent, dataRcvd, realizedLoss, realizedBurst}.
     *  (arrays carry doubles; first five are integral) */
    static double[] run(String proto, int N, int prop, int rate, int numpkt, int pktsize,
                        double p, double L, boolean ackB, long seed) {
        int netDelay = (int) (prop + (float) pktsize / (float) rate * 1000.0);   // same formula as ARQ.class
        BurstyNetwork net = new BurstyNetwork(netDelay, p, L, ackB, seed);
        Sender s; Receiver r;
        switch (proto) {
            case "SAW": s = new SAW_Sender(numpkt, pktsize, netDelay, 0); r = new SAW_Receiver(0); break;
            case "GBN": s = new GBN_Sender(numpkt, pktsize, netDelay, N, 0); r = new GBN_Receiver(0); break;
            case "SR":  s = new SR_Sender(numpkt, pktsize, netDelay, N, 0);  r = new SR_Receiver(0); break;
            default: throw new IllegalArgumentException("unknown protocol " + proto);
        }
        long t = 0;
        do {
            packet d = s.nextpacket(t);
            if (d != null) net.injectIpacket(t, d);
            packet ack = r.nextpacket();
            if (ack != null) net.injectCpacket(t, ack);
            Controlpacket c = net.deliverCpacket(t);
            if (c != null) s.acceptpacket(t, c);
            Informationpacket ip = net.deliverIpacket(t);
            if (ip != null) r.acceptpacket(ip);
            t++;
            if (t > MAX_TICKS) { t = -1; break; }
        } while (!s.allDone());
        return new double[]{t, net.numDrops(), net.numCpacketsSent(), net.numCpacketsReceived(),
                            net.numIpacketsSent(), net.numIpacketsReceived(),
                            net.realizedLoss(), net.realizedBurst()};
    }
}
