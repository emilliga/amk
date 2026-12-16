# Route to a built-in smartphone feature

Prepared 13 October 2026 for Emilio De Alba.

The practical route is to validate the keyboard with multilingual users, then offer either a preinstalled Android keyboard or an offline suggestion engine that a manufacturer can integrate into its existing keyboard. The current 0.1.0 alpha demonstrates setup, a shared Latin layout, accent access, and a small deterministic vocabulary. It is not yet a competitive language model or an integration-ready SDK.

## Where we could add value

Automatic multilingual typing already exists. [Microsoft's official documentation](https://support.microsoft.com/en-us/swiftkey-keyboard/how-to-use-microsoft-swiftkey-keyboard-with-more-than-one-language) says SwiftKey supports five simultaneous languages on Android and adjusts predictions without switching layouts for languages sharing an alphabet. [Google documents multilingual suggestions in Gboard](https://blog.google/products-and-platforms/products/search/gboard-now-on-android/).

Our proposed differentiation is a user-confirmed language profile that distinguishes spoken languages from learning languages, supports seven simultaneous Latin-script languages, and gives users control over suggestions without changing key positions. Whether this produces better results remains to be tested. The current learning label is a profile feature; it does not yet provide explanations, proficiency-adjusted suggestions, or a tutoring model.

## Evidence to gather before approaching manufacturers

Recruit 10–20 users who regularly write in at least three languages. Ask each to select their spoken and learning languages. Compare the prototype with their usual keyboard on the same consented test phrases, counterbalancing which keyboard they use first.

Record suggestion acceptance, incorrect suggestion rate, corrections per sentence, time to complete a phrase, and unwanted language changes. Include within-sentence language switches, names, shared words, omitted accents, Hungarian ő/ű, German ß, and Portuguese ã/õ. Keep test phrases separate from personal messages. Measure latency, memory use, package size, and battery impact on a midrange phone.

Predefine success criteria before looking at results. For example, require fewer unwanted suggestions and fewer manual corrections while maintaining responsive typing. These are proposed evaluation goals, not demonstrated advantages. Do not claim novelty, accuracy gains, GDPR compliance, or sales interest without supporting evidence.

## Integration options

1. **Preinstalled Android keyboard.** Ship the keyboard application, configuration screen, and local language packs as an optional keyboard in a manufacturer's device image. Use Android's standard InputMethodService architecture. The [Android input-method guide](https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method) explains the system integration.
2. **Engine integration.** Keep ranking and language-profile logic independent of the user interface. Define an SDK interface for prefix, recent context, enabled languages, proficiency labels, and ranked candidates. A partner can use its own keyboard layout and setup flow. The current LanguageEngine is separate from Android but still needs richer language packs, quality evaluation, and a stable integration contract.

## Partnership sequence

First prepare a working APK, a 60–90 second demonstration of mixed-language typing, and a concise measured comparison. Then seek a design partner or a small device trial. Ask for an engineering evaluation of an optional preinstall or engine integration. Commercial terms should follow a clear scope, support requirements, language-pack rights, and verified ownership of the deliverables.

[Samsung Next](https://www.samsungnext.com/) describes itself as Samsung Electronics' corporate venture arm and a route through Samsung's ecosystem. It is a potential startup-facing route to investigate after validation, not a confirmed keyboard procurement channel. For other manufacturers and existing keyboard vendors, identify their actual partnerships or product-development contact before outreach; customer support addresses are not necessarily appropriate.

No companies have been contacted, and no proposal has been sent. The immediate next milestone is a usable alpha and credible typing-quality evidence.
