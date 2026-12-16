# Earth-2 wind demo: from a question in Luna to a forecast found on Taxi Hub

> **Demo package.** `nvidia/earth2-wind` and `weather/core` are mock-ups written for this demo, with synthetic data. NVIDIA has not published them.

An energy trader asks Luna which wind farms will miss their delivery commitments. Orbital has the
farms, turbines, power curves and commitments, but no wind forecast. Luna finds an NVIDIA Earth-2
forecast package on Taxi Hub, asks to install it, and answers the question with it, all in one
conversation, with no integration work.

**The takeaway:** a research team publishes a model once. A desk finds it and uses it in a workflow
they already have, and the researchers never need to know about the desk's assets, contracts or systems.

## Run it

```bash
../../scripts/start.sh     # Taxi Hub (Docker), publishes the packages, then Orbital + Luna + Nebula
../../scripts/reset.sh     # back to before the install, ready to run again (~2 min)
../../scripts/stop.sh      # stops Orbital, Luna and Nebula; --hub stops Taxi Hub too
```

| | |
|---|---|
| Orbital (Luna) | <http://localhost:9522/default/wind-desk/copilot> |
| Taxi Hub web | <http://localhost:15473> |
| Taxi Hub API | <http://localhost:18480> |
| Stub services (Nebula) | <http://localhost:18790> |

**Run `scripts/reset.sh` before the demo, even right after starting.** It also clears Luna's cached
copy of the workspace, which otherwise remembers the installed package.

## The script

1. Open Luna and **select Ask** under the message box. A conversation can open in Build mode.

**Warm-up: show what Orbital already knows.** Ask these first, in the same conversation. Each one
joins services the desk already has, and Luna writes and runs the query.

> "Give me an overview of our wind farms: market region, turbine model, hub height and installed capacity in MW."

Joins the wind farm service and the turbine catalogue. Capacity (turbines × rated MW) is calculated
in the query. Six farms, 1,482 MW in total.

> "What are we contracted to deliver over the next 72 hours, and to whom? Show it per farm, with the totals by market region.

Joins the farms and the delivery commitments service. 42,682 MWh in total; ERCOT is 16,128 MWh.

Point out that nobody wrote the joins: the services share semantic types (`WindFarmId`,
`TurbineModelId`), so Orbital works out which calls to make.

**The trigger.**

2. Ask:
   > Which of our wind farms are likely to fall short of their contractual delivery commitments over the next 72 hours?

   Luna says nothing in the workspace provides `weather.HubHeightWindForecast` (the forecast the
   desk's generation model needs). A **Search Taxi Hub** card finds `nvidia/earth2-wind@0.1.0`,
   marked **Ready to use**, and Luna asks whether to install it.
3. Say **"Yes, install it"**. An **Install** card appears, then a query runs:

   | Farm | Committed | Expected | Short by |
   |---|---|---|---|
   | Llano Estacado Wind | 9,677 MWh | 5,702 MWh | 3,975 MWh |
   | Coastal Bend | 6,451 MWh | 3,149 MWh | 3,302 MWh |
   | Red River Ridge | 7,258 MWh | 6,366 MWh | 892 MWh |

   The other three (Prairie Gold, Medicine Bow, Tehachapi Pass) are in surplus. After the warm-ups,
   Luna usually adds each farm's region and counterparty, and a total shortfall of 8,169 MWh.
4. Follow up: *"When are those three farms at their weakest?"*
   Luna gives each farm's weakest 12-hour window.
5. Open the query card's **Results** to show the rows behind the answer. The lineage view should
   show the path (farms, turbine hub heights, the Earth-2 forecast, the desk's generation model,
   the commitments), but it hasn't been rehearsed: check it before showing it.

### What to point at

- **Nobody named a service.** Luna asked Taxi Hub for anything that returns the missing type.
  Taxi Hub answered from the packages' semantic types, and said it was callable with what the
  desk already has.
- **The integration is deterministic.** The answer is a TaxiQL query: the LLM chose the question,
  and Orbital's engine did the joins and the arithmetic (shortfall = commitment − expected).
- **The shared vocabulary.** `weather/core` (lat/long, hub height, the forecast shape) is a
  package both sides depend on. The desk's generation model was written against it before Earth-2
  existed. That is what lets a package from a stranger plug straight in.
- **Install is one line.** `nvidia/earth2-wind` is added to the desk project's `taxi.conf`, and
  Orbital downloads it from Taxi Hub. Show `workspace/energy-desk/taxi.conf` after the install.
- **Taxi Hub itself.** Show the package page at <http://localhost:15473>: its types, the service and the provenance.

## What's where

| | |
|---|---|
| `hub-packages/weather-core` | `weather/core@1.0.0`: the shared weather vocabulary |
| `hub-packages/nvidia-earth2-wind` | `nvidia/earth2-wind@0.1.0`: the Earth-2 forecast service |
| `workspace/energy-desk` | The desk's Orbital project: farms, turbines, commitments, generation model, Nebula stack |
| `orbital_data` | The Orbital data directory: one org, one workspace (`wind-desk`) |
| `scripts/` | Start, reset, stop, publish to the hub |

All data is synthetic and deterministic for a given forecast start (the next whole hour, UTC). A
high-pressure ridge over Texas becalms the three farms that fall short. It's in
`workspace/energy-desk/orbital/nebula/stack.nebula.kts`.

## The code behind it (spike branches, uncommitted)

| Repo | Worktree | Change |
|---|---|---|
| vyne | `~/dev/vyne/.claude/worktrees/taxi-hub-nvidia-demo-99c591` | `TaxiHub_Search` and `TaxiHub_InstallPackage` Orbital tools; tool results carry installed packages to Luna (`addedPackagesZip`); Taxi Hub card in the Luna chat |
| copilot | `~/dev/copilot-earth2-demo` (`spike/earth2-demo`) | Luna adds installed packages to its copy of the workspace; Ask prompt rule for "data isn't in the schema" |
| taxihub | `~/dev/taxihub-earth2-demo` (`spike/earth2-demo`) | `dev-seed.sh` can publish packages from another folder |

## Known rough edges

- If Luna says it will search Taxi Hub and then stops, reply **"Go ahead"**. It happened once
  before the prompt was tightened; three rehearsals since have gone straight to the search.
- Luna's summary is the one part that isn't deterministic. In one rehearsal it called a −720 MWh
  shortfall "the largest surplus". The query results are always right; open **Results** if a sentence looks off.
- Taxi Hub's search matches words, not meaning. The tool searches by the missing type first,
  which is reliable; a words-only search depends on the package's docs using the same words.
- The install rewrites `taxi.conf` in HOCON's own layout (sorted keys, `=`), so it looks
  reformatted rather than one line added.
- The Earth-2 package names its endpoint as `http://localhost:18790`, so it only works on this machine.
