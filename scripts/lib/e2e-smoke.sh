# The e2e smoke set, sourced by scripts/merge-gate.sh and scripts/master-verify.sh: the core loop, a combat with its close
# animation (CMB-001), undo, the catch-up and the rewind on return, and the web client (WebGameFlowTest: a game's turns in
# the browser against a phone).
# shellcheck shell=bash disable=SC2034
E2E_SMOKE=(
    org.asyncttwiz.e2e.CoreLoopTest
    org.asyncttwiz.e2e.CombatAnimationTest
    org.asyncttwiz.e2e.QuickUndoTest
    org.asyncttwiz.e2e.CatchUpPlaybackTest
    org.asyncttwiz.e2e.RewindOnReturnTest
    org.asyncttwiz.e2e.WebSmokeTest
    org.asyncttwiz.e2e.WebGameFlowTest
)
