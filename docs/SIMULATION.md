# Exchange stress test

Run `bash scripts/core-test.sh simulate` with Java 21. The 20 runs pair five seeds with two levels of demand for exclusive goods and two settings for the circulation response. With a given seed, every variant sees the same attempted trades. The old simulation.csv covers a previous model.

## Results over 90 simulated days

Each run starts with 500 spurs. Activity funds at most 124,800 new spurs. The ranges below come from the five seeds in Simulation.java.

| Claim interest | Stock response | Spurs issued | Closing stock | Completed resource sales |
| --- | --- | ---: | ---: | ---: |
| Regular | Off or 72 hours | 96,247–96,755 | 64–1,681 | 71,087–71,263 |
| Weak | Off | 96,247–96,755 | 94,709–95,131 | 71,087–71,263 |
| Weak | 72 hours | 34,506–34,780 | 32,979–33,111 | 31,372–31,633 |

The response reduced closing stock by about 65% under weak demand. It also reduced payable trades by more than half. A server needs useful repeat purchases to keep production rewarding. A low stock target can suppress trade when a few wealthy players hold most of the money.

## Assumptions

The market runs every 15 simulated seconds. Each day has eight empty hours and 16 active hours. The three successive 30-day periods have 5, 18 and 3 active players. Every ten active minutes each player offers a random default resource, first 64 units and then 4,096 from day 46. The latter tests the engine limit independently of inventory space. Each player also has a 10% or 0.5% chance of attempting a small claim purchase, with willingness to pay uniformly distributed from 10 to 40 spurs.

The test checks the shared wallet against the ledger and checks issuance plus reserves against accumulated authority. A single wallet, unlimited demand for claims, fixed arrival rates and no player-to-player trading simplify real faction behaviour. These runs cannot predict a live server's purchasing power.
