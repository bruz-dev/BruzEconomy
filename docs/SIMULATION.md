# Liquidity experiment

Run `bash scripts/core-test.sh simulate` with Java 21. The [results](simulation.csv) pair fixed-product pools with adaptive pools for five seeds over 90 simulated days. Each pair shares attempted orders and willingness to trade. One player is active for eight hours per day and five for the remainder. The combined wallet starts with 500 spurs. Every ten minutes players may offer 1–16 iron ingots or request one small claim. Only complete fills meeting their price limit and budget are accepted.

Adaptive liquidity earned greater absolute virtual profit in four of five pairs. For seed 113 it earned 1,381.31 versus 1,388.01. Mean slippage improved in only two pairs. Slippage measures the relative deviation of the continuous average execution price from the pre-trade marginal price, excluding whole-spur rounding. Profit uses sampled capital cost and actual settled turnover.

**Money supply grew in every run.** Adaptive runs issued 66,516–72,330 spurs and burned only 2,298–2,476. This scenario deliberately has few sinks. It tests accounting under sustained selling pressure, and gives no evidence of stable purchasing power. Track issuance, spending and failed fills in a test world. Tune virtual throughput and the shared issuance budget against actual activity before launch. These limited trials cannot establish optimal depth, fairness or convergence.
