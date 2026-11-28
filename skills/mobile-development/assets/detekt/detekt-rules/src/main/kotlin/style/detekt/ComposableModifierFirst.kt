package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtNamedFunction

class ComposableModifierFirst(config: Config) : Rule(
    config = config,
    description = "The `modifier` parameter of a composable comes first.",
) {

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)

        if (!function.isComposable) {
            return
        }

        val parameters = function.valueParameters
        val index = parameters.indexOfFirst { it.isModifier }

        if (index <= 0) {
            return
        }

        val message = "Move `modifier` to the first parameter of `${function.name}`."

        report(Finding(Entity.from(parameters[index]), message))
    }
}
