package style.detekt

import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtValueArgument

internal val KtCallExpression.calleeName: String?
    get() = calleeExpression?.text

internal val KtCallExpression.parenthesizedArguments: List<KtValueArgument>
    get() = valueArgumentList?.arguments.orEmpty()

internal val KtValueArgument.isUnnamed: Boolean
    get() = !isNamed() && getSpreadElement() == null

internal fun KtExpression?.isLiteral(): Boolean {
    return when (this) {
        is KtConstantExpression -> true
        is KtStringTemplateExpression -> !hasInterpolation()
        is KtPrefixExpression -> baseExpression is KtConstantExpression
        else -> false
    }
}

internal fun KtExpression?.isBooleanOrNullLiteral(): Boolean {
    return this is KtConstantExpression && text in setOf("true", "false", "null")
}
