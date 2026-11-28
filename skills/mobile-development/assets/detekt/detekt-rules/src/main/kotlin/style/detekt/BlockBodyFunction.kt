package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtNamedFunction

class BlockBodyFunction(config: Config) : Rule(
    config = config,
    description = "Functions have a block body, not `= expression`.",
) {

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)

        if (!function.hasBody() || function.hasBlockBody()) {
            return
        }

        val element = function.nameIdentifier ?: function

        val message = "Function `${function.name}` uses an expression body. Use a block body."

        report(Finding(Entity.from(element), message))
    }
}
