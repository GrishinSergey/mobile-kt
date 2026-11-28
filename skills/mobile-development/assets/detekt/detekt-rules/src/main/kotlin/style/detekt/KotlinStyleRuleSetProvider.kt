package style.detekt

import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class KotlinStyleRuleSetProvider : RuleSetProvider {

    override val ruleSetId: RuleSetId = RuleSetId("kotlin-style")

    override fun instance(): RuleSet {
        return RuleSet(
            id = ruleSetId,
            rules = listOf(
                ::BlockBodyFunction,
                ::ExplicitPropertyType,
                ::BackingPropertyExposure,
                ::UnnamedArguments,
                ::UnnamedCopyArguments,
                ::ComposableModifierFirst,
                ::ComposableParameterPerLine,
                ::ForbiddenCalls,
                ::DurationOverNumbers,
            ),
        )
    }
}
