package com.rewordly.app.domain.usecase

import com.rewordly.app.domain.model.Word

enum class TrainingMode { INTRO, CHOICE, GAP, TYPE, LISTEN, RECALL, SPEAK, PAIR }

fun matchesSpeech(target: String, alternatives: List<String>) =
    alternatives.any { it.trim().equals(target.trim(), ignoreCase = true) }

fun speechResult(target: String, alternatives: List<String>): String? =
    if (matchesSpeech(target, alternatives)) target else alternatives.firstOrNull { it.isNotBlank() }

fun translationPrompt(translation: String, target: String, others: List<String>): String {
    val common = others.maxOfOrNull { target.commonPrefixWith(it, ignoreCase = true).length } ?: return translation
    val hint = target.take((common + 1).coerceAtMost((target.length - 1).coerceAtLeast(0)))
    return "$translation · ${hint.padEnd(target.length, '_')}"
}

data class PairQuestion(val prompt: String, val answer: String, val other: String)

val confusableQuestions = listOf(
    PairQuestion("How will this ___ our plans?", "affect", "effect"),
    PairQuestion("The medicine had no ___.", "effect", "affect"),
    PairQuestion("Can I ___ your pen?", "borrow", "lend"),
    PairQuestion("Could you ___ me your pen?", "lend", "borrow"),
    PairQuestion("What did she ___?", "say", "tell"),
    PairQuestion("Please ___ me the truth.", "tell", "say"),
    PairQuestion("I have to ___ my homework.", "do", "make"),
    PairQuestion("We need to ___ a decision.", "make", "do"),
)

fun modeFor(streak: Int) = when (streak) {
    0 -> TrainingMode.CHOICE
    1 -> TrainingMode.GAP
    2 -> TrainingMode.TYPE
    3 -> TrainingMode.LISTEN
    else -> TrainingMode.RECALL
}

fun quickQueue(ids: List<String>) = ids.distinct().take(5)

fun wordPattern(target: String) = Regex(
    """(?<![\p{L}\p{N}])${Regex.escape(target.trim())}(?![\p{L}\p{N}])""",
    RegexOption.IGNORE_CASE,
)

fun mask(text: String, target: String): String? {
    if (target.isBlank()) return null
    return wordPattern(target).replace(text, "___").takeIf { it != text }
}

fun Word.gapExample() = examples.firstNotNullOfOrNull { example ->
    mask(example.text, text)?.let { example.copy(text = it) }
}
