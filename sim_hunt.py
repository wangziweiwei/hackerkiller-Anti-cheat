#!/usr/bin/env python3
"""Pure-logic simulation for DigActionSequence (2026-12-17 auto-hunt round)."""

class DigCheck:
    def __init__(self, max_start_age_ms=30000, seq_window_ms=100, min_buffer=2,
                 buffer_window_ms=8000, cooldown_ms=1500, join_grace_ms=5000):
        self.max_start_age_ms = max_start_age_ms
        self.seq_window_ms = seq_window_ms
        self.min_buffer = min_buffer
        self.buffer_window_ms = buffer_window_ms
        self.cooldown_ms = cooldown_ms
        self.join_grace_ms = join_grace_ms
        self.flags = 0
        self.last_reason = ""
        self.clear()

    def clear(self):
        self.active = False
        self.active_pos = None
        self.active_start = 0
        self.cancelled = False
        self.cancelled_at = 0
        self.last_end_pos = None
        self.last_end_at = 0
        self.last_end_finish = False
        self.buffer = 0
        self.buffer_start = 0
        self.last_flag = 0

    def violation(self, reason, now):
        if self.buffer_start == 0 or now - self.buffer_start > self.buffer_window_ms:
            self.buffer_start = now
            self.buffer = 0
        self.buffer += 1
        if self.buffer < self.min_buffer:
            return
        if now - self.last_flag < self.cooldown_ms:
            return
        self.buffer = 0
        self.buffer_start = now
        self.last_flag = now
        self.flags += 1
        self.last_reason = reason

    def on_dig(self, action, pos, now, gamemode="survival", join_time=0, teleport=False, vehicle=False):
        if gamemode in ("creative", "spectator") or teleport or vehicle:
            self.clear()
            return
        if now - join_time < self.join_grace_ms:
            return
        if action == "START":
            if (self.last_end_pos == pos and self.last_end_finish
                    and now - self.last_end_at <= self.seq_window_ms):
                self.violation("restart-after-finish", now)
            if (not self.active) or self.active_pos != pos:
                self.active = True
                self.active_pos = pos
                self.active_start = now
                self.cancelled = False
            self.last_end_pos = None
            return
        has_start = (self.active and self.active_pos == pos
                     and now - self.active_start <= self.max_start_age_ms)
        if action == "ABORT":
            if not has_start:
                self.violation("abort-without-start", now)
            else:
                self.active = False
                self.cancelled = True
                self.cancelled_at = now
            self.last_end_pos = pos
            self.last_end_at = now
            self.last_end_finish = False
        elif action == "FINISH":
            if not has_start:
                self.violation("finish-without-start", now)
            else:
                if self.cancelled and now - self.cancelled_at <= self.seq_window_ms:
                    self.violation("finish-after-abort", now)
                self.active = False
                self.cancelled = False
            self.last_end_pos = pos
            self.last_end_at = now
            self.last_end_finish = True


results = []
def check(name, cond):
    results.append((name, bool(cond)))
    print(("PASS " if cond else "FAIL ") + name)


P = (10, 64, 10)
Q = (10, 64, 11)
UP500 = (10, 564, 10)

# 1. MoonLight NoWeb: ABORT + FINISH for surrounding webs without START (two blocks)
c = DigCheck(); t = 10000
for pos in [P, Q]:
    c.on_dig("ABORT", pos, t); t += 1
    c.on_dig("FINISH", pos, t); t += 1
check("MoonLight NoWeb abort+finish flags", c.flags >= 1)

# 2. Alien FastWeb same pattern
c = DigCheck(); t = 10000
for _ in range(2):
    c.on_dig("ABORT", P, t); t += 1
    c.on_dig("FINISH", P, t); t += 1
check("Alien FastWeb flags", c.flags >= 1)

# 3. MoonLight NoFluid
c = DigCheck(); t = 10000
c.on_dig("ABORT", P, t); t += 1; c.on_dig("FINISH", P, t); t += 200
c.on_dig("ABORT", Q, t); t += 1; c.on_dig("FINISH", Q, t)
check("MoonLight NoFluid flags", c.flags >= 1)

# 4. Alien Velocity single STOP (needs two hits)
c = DigCheck(); t = 10000
c.on_dig("FINISH", P, t); t += 500
check("single finish-without-start does not flag yet", c.flags == 0)
c.on_dig("FINISH", P, t)
check("two finish-without-start flags", c.flags >= 1)

# 5. MoonLight Disabler Speed Mine: STOP then ABORT same block (two breaks)
c = DigCheck(); t = 10000
for pos in [P, Q]:
    c.on_dig("START", pos, t); t += 1000; c.on_dig("FINISH", pos, t); t += 1; c.on_dig("ABORT", pos, t); t += 500
check("Speed Mine finish-then-abort flags", c.flags >= 1)

# 6. Alien AutoMine: STOP target + ABORT pos.up(500) (two breaks)
c = DigCheck(); t = 10000
for pos in [P, Q]:
    c.on_dig("START", pos, t); t += 1000
    c.on_dig("FINISH", pos, t); t += 1
    c.on_dig("ABORT", UP500, t); t += 500
check("AutoMine far abort flags", c.flags >= 1)

# 7. Alien PacketMine single: START FINISH START ABORT same tick (two blocks)
c = DigCheck(); t = 10000
for pos in [P, Q]:
    c.on_dig("START", pos, t); c.on_dig("FINISH", pos, t + 1); c.on_dig("START", pos, t + 2); c.on_dig("ABORT", pos, t + 3); t += 500
check("PacketMine START-FINISH-START-ABORT flags", c.flags >= 1)

# 8. Alien PacketMine double: START ABORT FINISH START FINISH
c = DigCheck(); t = 10000
for a in ["START", "ABORT", "FINISH", "START", "FINISH"]:
    c.on_dig(a, P, t); t += 1
check("PacketMine double sequence flags", c.flags >= 1)

# 9. Vanilla start -> finish
c = DigCheck(); c.on_dig("START", P, 10000); c.on_dig("FINISH", P, 11500)
check("vanilla start-finish no flag", c.flags == 0)

# 10. Vanilla start -> abort (release mouse)
c = DigCheck(); c.on_dig("START", P, 10000); c.on_dig("ABORT", P, 10700)
check("vanilla start-abort no flag", c.flags == 0)

# 11. Vanilla start-abort then later start-finish same block
c = DigCheck(); c.on_dig("START", P, 10000); c.on_dig("ABORT", P, 10300)
c.on_dig("START", P, 12000); c.on_dig("FINISH", P, 13000)
check("vanilla abort then re-mine later no flag", c.flags == 0)

# 12. Two blocks mined normally
c = DigCheck(); c.on_dig("START", P, 10000); c.on_dig("FINISH", P, 11000)
c.on_dig("START", Q, 11001); c.on_dig("FINISH", Q, 12000)
check("vanilla sequential blocks no flag", c.flags == 0)

# 13. Creative instant break START->FINISH repeated
c = DigCheck(); t = 10000
for pos in [P, Q]:
    c.on_dig("START", pos, t, gamemode="creative"); c.on_dig("FINISH", pos, t + 1, gamemode="creative"); t += 2
check("creative exempt", c.flags == 0)

# 14. Join grace
c = DigCheck(); c.on_dig("ABORT", P, 1000, join_time=0); c.on_dig("FINISH", P, 1001, join_time=0)
check("join grace exempt", c.flags == 0)

# 15. Teleport resets state
c = DigCheck(); c.on_dig("START", P, 10000)
c.on_dig("FINISH", P, 11000, teleport=True)
c.on_dig("FINISH", P, 12000)
check("teleport clears active start (single later finish no flag)", c.flags == 0)

# 16. Vehicle exempt
c = DigCheck(); c.on_dig("ABORT", P, 10000, vehicle=True); c.on_dig("FINISH", P, 10001, vehicle=True)
check("vehicle exempt", c.flags == 0)

# 17. Start-cancel-finish (NoWeb style with START) flags
c = DigCheck(); t = 10000
for _ in range(2):
    c.on_dig("START", P, t); c.on_dig("ABORT", P, t + 1); c.on_dig("FINISH", P, t + 2); t += 500
check("START-ABORT-FINISH flags", c.flags >= 1)

# 18. Cooldown blocks immediate reflag
c = DigCheck(); t = 10000
for _ in range(6):
    c.on_dig("FINISH", P, t); c.on_dig("FINISH", Q, t + 1)
    t += 200
check("cooldown limits flags", c.flags == 1)

passed = sum(1 for _, ok in results if ok)
print(f"\n{passed}/{len(results)} passed")
raise SystemExit(0 if passed == len(results) else 1)
