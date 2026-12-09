# Reliable Data Transfer under Bursty Loss

This Networks course project uses a point-to-point Java simulator to ask how clustering packet losses changes completion time and retransmission overhead for Stop-and-Wait, Go-Back-N, and Selective Repeat. We vary the loss probability, the mean burst length, and the sender window. The comparison uses the supplied course protocol classes with a new channel and batch driver.

## Protocols

- **Stop-and-Wait (SAW)** sends one packet and waits for an acknowledgement (ACK). On timeout it resends that packet.
- **Go-Back-N (GBN)** allows up to `N` outstanding packets and uses cumulative ACKs. On timeout it resends the oldest outstanding packet and follows it with the other outstanding packets.
- **Selective Repeat (SR)** allows up to `N` outstanding packets, ACKs arrivals individually, and retransmits packets whose individual timers expire.

## Loss model

The Gilbert channel has a Good state that delivers every transmission and a Bad state that drops every transmission. For target loss probability `p` and mean burst length `L` in transmissions, `P(Bad → Good) = r = 1/L` and `P(Good → Bad) = q = p*r/(1-p)`. The stationary loss probability is `q/(q+r) = p` and the mean length of a Bad run is `1/r = L`. The initial state is drawn from the stationary distribution.

The channel transitions once per eligible transmission, including retransmissions, before deciding whether to drop it. Time spent waiting for a timeout does not advance the channel. With `L=0`, the simulator makes independent Bernoulli loss decisions with probability `p` instead. All saved experiments use reliable ACKs.

## Repository layout

| Path | Contents |
|---|---|
| [sim/](sim/) | Original course simulator and its [manual](sim/Read.me). |
| [arq_repo/src/](arq_repo/src/) | `ARQBurst.java` runs the simulations and emits CSV rows. `BurstyNetwork.java` implements the channel. |
| [arq_repo/lib/](arq_repo/lib/) | Compiled sender, receiver, and packet classes from the course simulator. |
| [arq_repo/build/](arq_repo/build/) | Precompiled burst simulator and its dependencies. |
| [arq_repo/](arq_repo/) | Four reference CSVs, described below. |
| [reproduce.ps1](reproduce.ps1) | PowerShell script that regenerates the four CSVs in a new directory. |

## Build and run

The precompiled classes target Java 8. Use a JDK to rebuild. The commands below use PowerShell on Windows and were tested with JDK 21. Run them from the repository root.

```powershell
New-Item -ItemType Directory -Force arq_repo/rebuild
javac -cp arq_repo/lib -d arq_repo/rebuild arq_repo/src/ARQBurst.java arq_repo/src/BurstyNetwork.java
java -cp 'arq_repo/rebuild;arq_repo/lib' ARQBurst SR 32 30 125000 10000 125 0.05 20 0 10 1
```

To run the same example with the supplied classes:

```powershell
java -cp arq_repo/build ARQBurst SR 32 30 125000 10000 125 0.05 20 0 10 1
```

On macOS and Linux, use `:` as the separator in a classpath with multiple entries.

```text
java -cp <classpath> ARQBurst PROTO N prop rate numpkt pktsize p L ackMode runs seed0
```

| Argument | Meaning |
|---|---|
| `PROTO` | `SAW`, `GBN`, or `SR`, in uppercase. |
| `N` | Sender window for GBN or SR. Use 1 for SAW, which ignores this value. |
| `prop` | One-way propagation delay in milliseconds. |
| `rate` | Link data rate in bytes per second. |
| `numpkt` | Number of data packets in the transfer. |
| `pktsize` | Data packet size in bytes. |
| `p` | Target loss probability as a fraction. For example, `0.05` means 5%. |
| `L` | Mean burst length in transmissions. Use 0 for independent losses. For positive loss in burst mode, use `L >= 1` with `q <= 1`. |
| `ackMode` | 0 gives reliable ACKs. 1 subjects ACKs to the same loss process as data. |
| `runs` | Number of replications. |
| `seed0` | First random seed. Run index `i` uses seed `seed0+i`, starting at `i=0`. |

## Reproduce the experiments

The script runs the full matrix below with the precompiled simulator. It requires a new output directory, and it preserves all rows with `time=-1`.

```powershell
.\reproduce.ps1 -OutputDirectory reproduced-results
# Or replay using the freshly compiled classes.
.\reproduce.ps1 -OutputDirectory rebuilt-results -ClassPath 'arq_repo/rebuild;arq_repo/lib'
```

Every run uses 30 ms propagation, 125,000 bytes/s, 10,000 packets of 125 bytes, and `ackMode=0`. Each configuration uses seeds 1–10, except for the lossless baseline, which uses seed 1 only.

| Reference file | Configurations | Rows |
|---|---|---:|
| [resultatsA.csv](arq_repo/resultatsA.csv) | 5% loss with `L=2,5,20,50`. SAW at `N=1`, GBN and SR at `N=32`. | 120 |
| [resultatsB.csv](arq_repo/resultatsB.csv) | 1%, 2%, and 10% loss, each with `L=0` and `L=10`. Same windows as A. | 180 |
| [resultatsC.csv](arq_repo/resultatsC.csv) | 5% loss with `L=10`. GBN and SR at `N=2,4,8,16`. | 80 |
| [resultatsMissing.csv](arq_repo/resultatsMissing.csv) | Lossless and 5% independent loss for SAW at `N=1` and GBN and SR at `N=8,32`. Also 5% loss with `L=10` for SAW at `N=1` and GBN and SR at `N=32`. | 85 |

For individual replay or inspection, the following commands show every simulator invocation as a PowerShell loop. They print rows to the terminal.

```powershell
function Run-Arq($proto, $window, $loss, $length, $runs = 10) {
    java -cp arq_repo/build ARQBurst $proto $window 30 125000 10000 125 $loss $length 0 $runs 1
}

# A
foreach ($length in 2, 5, 20, 50) {
    Run-Arq SAW 1 '0.05' $length
    Run-Arq GBN 32 '0.05' $length
    Run-Arq SR 32 '0.05' $length
}

# B
foreach ($loss in '0.01', '0.02', '0.10') {
    foreach ($length in 0, 10) {
        Run-Arq SAW 1 $loss $length
        Run-Arq GBN 32 $loss $length
        Run-Arq SR 32 $loss $length
    }
}

# C
foreach ($window in 2, 4, 8, 16) {
    Run-Arq GBN $window '0.05' 10
    Run-Arq SR $window '0.05' 10
}

# Missing configurations
foreach ($condition in @(@('0', 1), @('0.05', 10))) {
    $loss, $runs = $condition
    Run-Arq SAW 1 $loss 0 $runs
    Run-Arq GBN 8 $loss 0 $runs
    Run-Arq GBN 32 $loss 0 $runs
    Run-Arq SR 8 $loss 0 $runs
    Run-Arq SR 32 $loss 0 $runs
}
Run-Arq SAW 1 '0.05' 10
Run-Arq GBN 32 '0.05' 10
Run-Arq SR 32 '0.05' 10
```

### CSV columns

The files are headerless UTF-16 LE CSVs with one row per run. These are the column names in order.

```text
protocol,N,prop_ms,rate_bytes_s,numpkt,pktsize_bytes,p,L,ackMode,run,seed,time,dropped,ctrlSent,ctrlRcvd,dataSent,dataRcvd,realizedLoss,realizedBurst
```

`time` is the number of simulated millisecond ticks until the sender reports completion. `dropped` counts losses. The `Sent` and `Rcvd` fields count network injections and arrivals, including duplicate data arrivals. `realizedLoss` is the fraction of eligible transmissions lost. `realizedBurst` is the number of losses divided by the number of observed loss runs, or zero when there are no losses. For completed runs, `dataSent - numpkt` gives the extra data transmissions.

## Known issues and scope

The inherited GBN receiver can advance its cumulative ACK state when it receives an old duplicate. The sender can then discard a packet that the receiver still needs, causing the transfer to stall. The driver reports `time=-1` when the run exceeds 20,000,000 ticks. With `N=8`, this occurred in **2 of 10** runs at 5% bursty loss with `L=10` (C, seeds 1 and 5) and **9 of 10** runs at 5% independent loss (Missing, all seeds except 3). Report these counts separately from completed-run timings.

The simulator models packet drops, fixed delays, and fixed retransmission timers. It stops when the sender reports completion. The inherited SR receiver ACKs packets individually without modeling an application delivery buffer, and the simulator does not verify end-to-end in-order delivery. The results describe these course implementations and the tested settings. The CSVs contain individual runs, with no aggregated statistics or confidence intervals.
