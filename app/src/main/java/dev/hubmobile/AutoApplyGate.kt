package dev.hubmobile

/** Session-only generation token. Turning off invalidates queued/preflight previews.
 * A write which has already passed the final start check may finish and verify.
 */
internal class AutoApplyGate {
    private var epoch=0L
    private var enabled=false
    @Synchronized fun enable(){epoch++;enabled=true}
    @Synchronized fun disable(){epoch++;enabled=false}
    @Synchronized fun ticket():Long?=if(enabled)epoch else null
    @Synchronized fun valid(ticket:Long):Boolean=enabled&&epoch==ticket
}
internal class PreviewCancelled:Exception("Автоприменение отключено")
