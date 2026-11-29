import java.util.LinkedList;
import java.util.Random;

/**
 * Drop-in replacement for the course's Network class, with a two-state
 * (Good/Bad) Gilbert channel generating BURSTY packet losses.
 *
 * Channel parameters (user-facing):
 *   avgLoss   : long-run packet loss probability p  (loss intensity)
 *   meanBurst : mean length L of a loss burst, in consecutive transmissions
 *               (L <= 0  ==> independent Bernoulli losses with probability p = baseline)
 *
 * Gilbert model (loss prob. 0 in Good, 1 in Bad):
 *   P(Bad->Good) = r = 1/L           => mean burst length = L
 *   P(Good->Bad) = q = p*r/(1-p)     => stationary P(Bad) = q/(q+r) = p
 *
 * The chain advances once per transmitted DATA packet (retransmissions included).
 * If burstyAcks==true, ACKs also use (and advance) the same chain; otherwise ACKs are never lost.
 */
class BurstyNetwork {
    private final int delay;
    private final LinkedList<packet> senderQ = new LinkedList<>();
    private final LinkedList<packet> receiverQ = new LinkedList<>();
    private final Random rnd;

    private final double p, q, r;
    private final boolean iid, burstyAcks;
    private boolean bad;

    private long numDropped = 0, numCFsSent = 0, numCFsRcvd = 0, numIFsSent = 0, numIFsRcvd = 0;
    // statistics to validate the channel
    private long lossEvents = 0, burstCount = 0, uses = 0;
    private boolean prevLost = false;

    BurstyNetwork(int delay, double avgLoss, double meanBurst, boolean burstyAcks, long seed) {
        this.delay = delay;
        this.p = avgLoss;
        this.burstyAcks = burstyAcks;
        this.rnd = new Random(seed);
        this.iid = meanBurst <= 0 || avgLoss <= 0;
        if (iid) { r = 1; q = avgLoss; }
        else {
            if (meanBurst < 1) throw new IllegalArgumentException("meanBurst must be >= 1");
            r = 1.0 / meanBurst;
            q = avgLoss * r / (1.0 - avgLoss);
            if (q > 1) throw new IllegalArgumentException("infeasible (p, L): q=" + q + " > 1");
        }
        this.bad = rnd.nextDouble() < avgLoss; // start from stationary distribution
    }

    /** Advance the channel by one transmission and tell whether it is lost. */
    private boolean channelLoses() {
        boolean lost;
        if (iid) {
            lost = rnd.nextDouble() < p;
        } else {
            bad = bad ? (rnd.nextDouble() >= r) : (rnd.nextDouble() < q);
            lost = bad;
        }
        uses++;
        if (lost) { lossEvents++; numDropped++; if (!prevLost) burstCount++; }
        prevLost = lost;
        return lost;
    }

    public void injectIpacket(long t, packet pk) {
        numIFsSent++;
        if (channelLoses()) return;
        pk.setInjectionTime(t);
        pk.setError(false);
        senderQ.addLast(pk);
    }

    public void injectCpacket(long t, packet pk) {
        numCFsSent++;
        if (burstyAcks && channelLoses()) return;
        pk.setInjectionTime(t);
        receiverQ.addLast(pk);
    }

    public Controlpacket deliverCpacket(long t) {
        Controlpacket c = null;
        if (receiverQ.size() != 0) {
            c = (Controlpacket) receiverQ.removeFirst();
            if (t >= c.injectionTime() + delay - 1) { numCFsRcvd++; return c; }
            receiverQ.addFirst(c); c = null;
        }
        return c;
    }

    public Informationpacket deliverIpacket(long t) {
        Informationpacket d = null;
        if (senderQ.size() != 0) {
            d = (Informationpacket) senderQ.removeFirst();
            if (t >= d.injectionTime() + delay - 1) { numIFsRcvd++; return d; }
            senderQ.addFirst(d); d = null;
        }
        return d;
    }

    public long numDrops() { return numDropped; }
    public long numCpacketsSent() { return numCFsSent; }
    public long numCpacketsReceived() { return numCFsRcvd; }
    public long numIpacketsSent() { return numIFsSent; }
    public long numIpacketsReceived() { return numIFsRcvd; }
    public double realizedLoss() { return uses == 0 ? 0 : (double) lossEvents / uses; }
    public double realizedBurst() { return burstCount == 0 ? 0 : (double) lossEvents / burstCount; }
}
