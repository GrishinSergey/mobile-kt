package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.psiUtil.anyDescendantOfType

class DurationOverNumbers(config: Config) : Rule(
    config = config,
    description = "Time spans are `Duration` (`5.seconds`), never raw numbers of milliseconds or seconds.",
) {

    @Configuration("Calls whose time argument must be a Duration")
    private val timedFunctions: List<String> by config(DEFAULT_TIMED_FUNCTIONS)

    @Configuration("Name suffixes that mark a number holding a time span")
    private val unitSuffixes: List<String> by config(DEFAULT_UNIT_SUFFIXES)

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        val name = expression.calleeName ?: return

        if (name !in timedFunctions) {
            return
        }

        val numeric = expression.parenthesizedArguments
            .mapNotNull { it.getArgumentExpression() }
            .firstOrNull { it.isNumber() }
            ?: return

        val message = "`$name(${numeric.text})`: pass a Duration (`5.seconds`, `300.milliseconds`)."

        report(Finding(Entity.from(numeric), message))
    }

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)

        checkDeclaration(property)
    }

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)

        checkDeclaration(parameter)
    }

    private fun checkDeclaration(declaration: KtCallableDeclaration) {
        val name = declaration.name ?: return
        val type = declaration.typeReference?.text?.removeSuffix("?")
        val numberType = type in NUMBER_TYPES
        val timeName = unitSuffixes.any { suffix -> name.endsWith(suffix) }

        if (!numberType || !timeName) {
            return
        }

        val element = declaration.nameIdentifier ?: declaration
        val message = "`$name: $type` holds a time span. Use `Duration`."

        report(Finding(Entity.from(element), message))
    }

    private fun KtExpression.isNumber(): Boolean {
        val arithmetic = this is KtBinaryExpression && !anyDescendantOfType<KtNameReferenceExpression>()

        return (this is KtConstantExpression && text.first().isDigit()) || arithmetic
    }

    private companion object {
        val NUMBER_TYPES: Set<String> = setOf("Int", "Long", "Double", "Float")

        val DEFAULT_TIMED_FUNCTIONS: List<String> = listOf(
            "delay", "withTimeout", "withTimeoutOrNull", "debounce", "sample", "timeout",
        )

        val DEFAULT_UNIT_SUFFIXES: List<String> = listOf(
            "Millis", "Ms", "Seconds", "Secs", "Minutes", "Hours", "Nanos",
        )
    }
}
