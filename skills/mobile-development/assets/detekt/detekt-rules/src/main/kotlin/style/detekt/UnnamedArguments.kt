package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.psiUtil.parents

class UnnamedArguments(config: Config) : Rule(
    config = config,
    description = "Calls with many arguments and bare literal arguments use named arguments.",
) {

    @Configuration("Calls with at least this many arguments must name all of them")
    private val threshold: Int by config(3)

    @Configuration("Allow one number or string literal without a name; boolean and null are always named")
    private val allowSingleLiteral: Boolean by config(true)

    @Configuration("Inside composable functions every literal is named, even a single one")
    private val strictInComposables: Boolean by config(true)

    @Configuration("Functions that are skipped: varargs builders, preconditions, logging")
    private val ignoredFunctions: List<String> by config(DEFAULT_IGNORED)

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        val name = expression.calleeName ?: return
        val arguments = expression.parenthesizedArguments
        val unnamed = arguments.filter { it.isUnnamed }

        if (name in ignoredFunctions || name == "copy" || unnamed.isEmpty()) {
            return
        }

        if (arguments.size >= threshold) {
            val message = "`$name` takes ${arguments.size} arguments. Name all of them."

            report(Finding(Entity.from(expression), message))

            return
        }

        val composable = strictInComposables && expression.isInsideComposable()
        val single = arguments.size == 1 && !composable
        val bareLiterals = unnamed.filter { argument ->
            val expressionValue = argument.getArgumentExpression()
            val allowed = allowSingleLiteral && single && !expressionValue.isBooleanOrNullLiteral()

            expressionValue.isLiteral() && !allowed
        }

        bareLiterals.forEach { argument ->
            val message = "Literal `${argument.text}` passed to `$name` without a parameter name."

            report(Finding(Entity.from(argument), message))
        }
    }

    private fun KtCallExpression.isInsideComposable(): Boolean {
        return parents.any { parent -> parent is KtNamedFunction && parent.isComposable }
    }

    private companion object {
        val DEFAULT_IGNORED: List<String> = listOf(
            "listOf", "setOf", "mapOf", "arrayOf", "listOfNotNull", "setOfNotNull",
            "mutableListOf", "mutableSetOf", "mutableMapOf",
            "persistentListOf", "persistentSetOf", "persistentMapOf",
            "require", "check", "error", "requireNotNull", "checkNotNull", "TODO",
            "println", "print", "maxOf", "minOf", "Pair", "Triple",
            "stringResource", "pluralStringResource", "getString", "getPluralString",
        )
    }
}
