# Units 3+4 Spec: C1 OSActionAgentService.kt + C3 ActionRouter.kt
Goal: Service hooks window events, compiles+masks layout into a StateFlow; ActionRouter executes ActionSchema via the 150ms/3000ms polling guard.
Implementation: core/OSActionAgentService.kt (config in code in onServiceConnected, lifecycle scope, [PERCEPTION] logs, 16ms telemetry); executor/ActionRouter.kt (find by viewId, CLICK node/coordinate fallback, INPUT_TEXT via ACTION_SET_TEXT bundle, SCROLL on target or first scrollable, all obtained nodes recycled).
Verify: compiles against android.jar + coroutines; device verification pending.
