package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression

class UnnamedCopyArguments(config: Config) : Rule(
    config = config,
    description = "Every argument of `copy` is named.",
) {

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        if (expression.calleeName != "copy") {
            return
        }

        expression.parenthesizedArguments
            .filter { it.isUnnamed }
            .forEach { argument ->
                val message = "`copy` argument `${argument.text}` has no parameter name."

                report(Finding(Entity.from(argument), message))
            }
    }
}
