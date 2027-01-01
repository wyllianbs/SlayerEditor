package com.slayereditor.app.testing

/**
 * A known problem from the code review that is not fixed yet (finding [id]). [block]
 * holds the assertions of the FIXED behavior, so today it must fail: the build stays
 * green while the problem is open. Once a fix makes the block pass, this throws and
 * asks for the pending() wrapper to be removed, so the check then guards the fix.
 *
 * Only a failed assertion counts as "still pending"; any other exception means the
 * test itself is broken and is rethrown as is.
 */
fun pending(id: String, problem: String, block: () -> Unit) {
    try {
        block()
    } catch (e: AssertionError) {
        println("PENDING [$id] $problem -> ${e.message?.lineSequence()?.firstOrNull().orEmpty()}")
        return
    }
    throw AssertionError("[$id] passes now ($problem): remove pending() so this check stays on.")
}
