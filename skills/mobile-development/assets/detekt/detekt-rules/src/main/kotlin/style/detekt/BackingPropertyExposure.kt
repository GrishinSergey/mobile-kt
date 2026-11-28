package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.anyDescendantOfType

class BackingPropertyExposure(config: Config) : Rule(
    config = config,
    description = "A private `_backing` property is exposed through `get()`, not through an initializer.",
) {

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)

        val initializer = property.initializer
        val isPrivate = property.hasModifier(KtTokens.PRIVATE_KEYWORD)

        if (property.isLocal || isPrivate || initializer == null) {
            return
        }

        val readsBackingProperty = initializer.anyDescendantOfType<KtSimpleNameExpression> { name ->
            name.getReferencedName().let { it.length > 1 && it.startsWith("_") }
        }
        val referencedName = (initializer as? KtSimpleNameExpression)?.getReferencedName()
        val isBackingReference = referencedName?.startsWith("_") == true

        if (!readsBackingProperty && !isBackingReference) {
            return
        }

        val element = property.nameIdentifier ?: property

        val message = "Expose `${property.name}` through `get()` instead of an initializer."

        report(Finding(Entity.from(element), message))
    }
}
