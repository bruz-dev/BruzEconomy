# Seeded 90-day policy experiment

Java 21 executed all ten scenarios locally. 20 heterogeneous agents start with 500 spurs each. Their productive capacity, costs, liquidity, travel interval, activity phase, claim purchases and simple private transfers differ. The comparator disables reference feedback and sets marginal decay to 0.01 (near-fixed, not exactly flat). Both use the same monetary controller. Every hourly iteration asserts money conservation, no negative agent balances and nonnegative budget. Results are in simulation.csv.

Five-seed means:

| Metric | Near-fixed | Adaptive |
| --- | ---: | ---: |
| Mean absolute relative money-stock error after day 14 | 15.22% | 6.28% |
| Final stock (target 110,000) | 103,811 | 106,802 |
| Vendor issuance concentration HHI | .0724 | .0562 |
| Unfilled offered units | 975,982 | 1,110,276 |
| Strategic purchases | 561.4 | 819 |
| Players able to afford a small anchor at end | 20 | 20 |

No positive overshoot was observed in these runs. The higher unfilled offered units in the adaptive model is a material trade-off, not a success metric. The offered count is only from positive and profitable partial quotes; it does not measure all latent offers. The agents do not model real recipes, physical routes, full inventory constraints, agent entry/exit, technology adoption or long-term price-responsive capital investment. The simulated claim cap is per agent, a crude proxy for faction caps. The simulation is not evidence of live economic stability; run stress tests with real pack recipes and actual player behavior before activation.

Run `bash scripts/core-test.sh simulate` with JDK 21. Default mode runs CoreTest and StoreTest.
