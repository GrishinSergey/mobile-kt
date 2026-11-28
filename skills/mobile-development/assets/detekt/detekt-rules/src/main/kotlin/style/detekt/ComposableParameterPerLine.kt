package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtNamedFunction

class ComposableParameterPerLine(config: Config) : Rule(
    config = config,
    description = "A composable with several parameters declares each on its own line.",
) {

    @Configuration("From this many parameters every parameter goes on its own line")
    private val threshold: Int by config(3)

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)

        val list = function.valueParameterList ?: return
        val parameters = list.parameters

        if (!function.isComposable || parameters.size < threshold) {
            return
        }

        val listStart = list.textRange.startOffset
        val text = list.text
        val boundaries = listOf(0) + parameters.map { it.textRange.startOffset - listStart }
        val sharedLine = boundaries.zipWithNext().any { (from, to) -> '\n' !in text.substring(from, to) }

        if (sharedLine) {
            report(Finding(Entity.from(list), "Put every parameter of `${function.name}` on its own line."))
        }
    }
}
