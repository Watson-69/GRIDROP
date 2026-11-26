# PROGRESS.md
Current phase: 0
Last green phase: 0
## Gates
- P0 [x] 2026-11-26 | npm test | PASS (13/13 tests passed: empty transfer verified, sample offer validated) | 404c78d
- P1 [ ] pending | two processes on one machine via --loopback exchange a file and print byte-identical SHA-256; wrong code -> CODE_MISMATCH and lockout at attempt 10; Wireshark/tcpdump on the loopback shows no plaintext filename | pending | uncommitted
- P2 [ ] pending | 10k shuffled/dropped/duplicated chunk runs -> byte-identical file on both targets; one corrupted byte -> HASH_MISMATCH and nothing written | pending | uncommitted
- P3 [ ] pending | 2 GB Android->Android over real Wi-Fi; kill app mid-way; resume completes; hash matches; notification shows progress; history row correct | pending | uncommitted
- P4 [ ] pending | a non-technical user hosts, a second user joins by typing the code, and a photo arrives with no docs | pending | uncommitted
- P5 [ ] pending | Android<->Windows both directions, 2 GB, app restart mid-transfer; hash matches; history shape identical to Android | pending | uncommitted
- P6 [ ] pending | replaying the log yields exactly IDLE->TRAY_OPEN->HOLDING->ARMED->SENDING->DONE with zero false triggers; 100 noise frames -> 0 transitions | pending | uncommitted
- P7 [ ] pending | same recorded log -> identical transition trace to Android | pending | uncommitted
- P8 [ ] pending | matrix green, no crash, every failure user-readable | pending | uncommitted
## Stubs
- None (Phase 0 specifies repo scaffolding, specs, schema, fixtures, CI, and test harness)
## Blockers
- None
## Decisions log
- 2026-11-26 | Phase 0 initialization | Established contract-first specification repository, JSON Schema with polymorphic message typing, and failing-by-design test harness
