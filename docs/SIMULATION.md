# Clearing cadence

Run `bash scripts/core-test.sh simulate` on Java 21. The synthetic day repeats two hours with six active players except for the first 15 minutes of each cycle. Equal group budgets fund ore and a thin market. Every 15 seconds the factory supplies 64 ore, a rival supplies 32 every seventh step, and a hoarder submits 1,024 just before each hourly boundary. A fourth player supplies one rare item every 121 steps. Trends are disabled.

| Seconds | Allocated paid | Solo item windows | Mean wait (s) | Price SD | Dust retained (µSpurs) | Player-item credits | Clears | Snapshot µs |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 15 | 99.29% | 85.47% | 15 | 1.202 | 739 | 6655 | 5760 | 2846 |
| 60 | 99.29% | 44.02% | 37.4 | 2.344 | 748 | 2335 | 1440 | 3397 |
| 300 | 99.41% | 14.29% | 157.1 | 4.666 | 288 | 648 | 288 | 3375 |
| 900 | 99.41% | 33.33% | 456.5 | 6.469 | 109 | 264 | 96 | 4388 |
| 3600 | 100% | 50% | 1805 | 6.694 | 37 | 96 | 24 | 3028 |

| Seconds | Factory (368640 units) | Rival (26336) | Hoarder (24576) | Rare (48) |
| ---: | ---: | ---: | ---: | ---: |
| 15 | 597.30 | 29.89 | 2.81 | 621 |
| 60 | 581.14 | 39.39 | 9.46 | 621 |
| 300 | 564.11 | 40.24 | 25.64 | 622.5 |
| 900 | 554.53 | 39.60 | 35.87 | 622.5 |
| 3600 | 553.54 | 39.55 | 36.90 | 630 |

Income is in Spurs. Solo rates and pooled price standard deviation use supplied item windows. Wait is per submission. Dust sums post-payment residuals, which remain available. Snapshot time averages the first 20 atomic saves on a development filesystem. The live server also snapshots every 15 seconds and journals external operations separately. Benchmark with actual world data before deployment.

The sole rare supplier captures almost half the total allowance. Check empty and monopolised groups before widening the window. Five minutes pools the two ore producers more consistently on this trace. Longer windows also increase the share earned by the hourly hoarder. Start at one minute and compare your own participation and latency.
