package com.paath.app.coach

/** Who wrote the practice: the on-device language model, or Paath's built-in templates. */
enum class CoachSource { AI, BUILT_IN }

/**
 * What the coach says and gives the child to read after a page.
 *
 * @property feedback one short, warm sentence spoken to the child.
 * @property question one simple question about the page, asked aloud.
 * @property story a short practice story that uses every target word.
 */
data class CoachPlan(
    val feedback: String,
    val question: String,
    val story: String,
    val source: CoachSource,
)
