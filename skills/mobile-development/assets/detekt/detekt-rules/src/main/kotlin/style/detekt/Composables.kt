package style.detekt

import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter

internal val KtNamedFunction.isComposable: Boolean
    get() = annotationEntries.any { it.shortName?.asString() == "Composable" }

internal val KtParameter.isModifier: Boolean
    get() = name == "modifier" || typeReference?.text == "Modifier"
