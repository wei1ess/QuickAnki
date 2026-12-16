package com.custom.quickanki.overlay

import android.os.Bundle
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * 为挂载在 AccessibilityService 悬浮窗中的 Jetpack Compose 视图提供完整的
 * LifecycleOwner、ViewModelStoreOwner 与 SavedStateRegistryOwner 宿主环境，
 * 避免无 Activity 场景下出现 ViewTreeLifecycleOwner not found 异常。
 */
class OverlayComposeLifecycleOwner :
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    private var isRestored = false
    private var isDestroyed = false

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    /**
     * 在将根视图添加到 WindowManager 之前调用，把三个 ViewTree Owner 绑定到视图树。
     */
    fun attachToView(rootView: View) {
        rootView.setViewTreeLifecycleOwner(this)
        rootView.setViewTreeViewModelStoreOwner(this)
        rootView.setViewTreeSavedStateRegistryOwner(this)
    }

    /**
     * 解绑视图树上的 Owner 引用，防止视图销毁后持有残留对象。
     */
    fun detachFromView(rootView: View) {
        rootView.setViewTreeLifecycleOwner(null)
        rootView.setViewTreeViewModelStoreOwner(null)
        rootView.setViewTreeSavedStateRegistryOwner(null)
    }

    fun onCreate(savedState: Bundle? = null) {
        if (isDestroyed) return
        if (!isRestored) {
            savedStateRegistryController.performAttach()
            savedStateRegistryController.performRestore(savedState)
            isRestored = true
        }
        moveToState(Lifecycle.State.CREATED)
    }

    fun onStart() {
        if (isDestroyed) return
        if (!isRestored) onCreate()
        moveToState(Lifecycle.State.STARTED)
    }

    fun onResume() {
        if (isDestroyed) return
        if (!isRestored) onCreate()
        moveToState(Lifecycle.State.RESUMED)
    }

    fun onPause() {
        if (isDestroyed) return
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            moveToState(Lifecycle.State.STARTED)
        }
    }

    fun onStop() {
        if (isDestroyed) return
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            moveToState(Lifecycle.State.CREATED)
        }
    }

    fun onDestroy() {
        if (isDestroyed) return
        isDestroyed = true
        if (lifecycleRegistry.currentState != Lifecycle.State.INITIALIZED) {
            moveToState(Lifecycle.State.DESTROYED)
        }
        store.clear()
    }

    /**
     * 一步完成 CREATED -> STARTED -> RESUMED 状态迁移，供悬浮窗首次挂载使用。
     */
    fun activate() {
        onCreate()
        onStart()
        onResume()
    }

    /**
     * 安全回退生命周期并销毁 ViewModelStore，供悬浮窗移除时调用。
     */
    fun deactivateAndDestroy() {
        onPause()
        onStop()
        onDestroy()
    }

    private fun moveToState(target: Lifecycle.State) {
        if (lifecycleRegistry.currentState != target) {
            lifecycleRegistry.currentState = target
        }
    }
}
