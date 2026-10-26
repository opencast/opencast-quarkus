# ADR-0007: In-process update events

Status: **Accepted 2026-10-21**

Rationale from the human: change as little code as possible. Refactoring the events may come later, but not as part of the port.

## What exists today (read from the code)
`message-broker-api` is **no longer a message broker** (no JMS / ActiveMQ code is left). It consists of 8 files: three
handler interfaces and the item types they receive:

| Interface | Item | Producer | Example consumers |
|---|---|---|---|
| `SeriesUpdateHandler` | `SeriesItem` | `SeriesServiceImpl` | `ConductingSeriesUpdatedEventHandler` (conductor) |
| `AssetManagerUpdateHandler` | `AssetManagerItem` | `AssetManagerImpl` | `ConductingEpisodeUpdatedEventHandler` (conductor), `AssetManagerEventUpdateHandler` (live-schedule) |

In `conductor`, `ConductingEpisodeUpdatedEventHandler` and `ConductingSeriesUpdatedEventHandler` delegate to the plain
components `AssetManagerUpdatedEventHandler`, `SearchUpdatedEventHandler` and `OaiPmhUpdatedEventHandler`, which do not
implement the interfaces themselves.
| `SchedulerUpdateHandler` | `SchedulerItem(List)` | `SchedulerServiceImpl` | `SchedulerEventUpdateHandler` (live-schedule) |

Producers keep a `CopyOnWriteArrayList` of handlers (bound dynamically by OSGi `add…/remove…` methods) and call them
**synchronously in the same JVM**. Cross-node effects happen through the remote service calls and the shared
database / search index, not through events.

## Decision
- **Keep the three interfaces and item types unchanged.** Handlers become CDI beans implementing them; producers inject
  `@All List<…Handler>` (or `Instance<…>`) instead of maintaining the list. Behaviour (synchronous, same JVM, in
  registration order if relevant) is unchanged.
- No new cross-node event bus is introduced. If one is wanted later, it is a new decision.
- Where order or failure isolation between handlers matters, the ledger records it and a test covers it.

## Notes
- The `message-broker-api` module stays as a plain api module (`copy`).
- Conductor modules (6 files use the items) are among the first `adapt` candidates after the slice.
