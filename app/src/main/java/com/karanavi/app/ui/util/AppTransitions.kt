package com.karanavi.app.ui.util

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/**
 * 全局统一的简约自然页面切换动画规范（借鉴 Material 3 Shared Axis，无过长交叉淡入闪烁）。
 */
object AppTransitions {
    private const val PUSH_DURATION_MS = 240
    private const val FADE_IN_DURATION_MS = 200
    private const val FADE_OUT_DURATION_MS = 160
    private const val TAB_DURATION_MS = 200

    /** 二级页面压栈动画（进入详情页、历史、设置等） */
    fun pushForward(): ContentTransform {
        val enter = slideInHorizontally(
            animationSpec = tween(durationMillis = PUSH_DURATION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { (it * 0.16f).toInt() }
        ) + fadeIn(animationSpec = tween(durationMillis = FADE_IN_DURATION_MS, easing = FastOutSlowInEasing))
        val exit = slideOutHorizontally(
            animationSpec = tween(durationMillis = PUSH_DURATION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { -(it * 0.08f).toInt() }
        ) + fadeOut(animationSpec = tween(durationMillis = FADE_OUT_DURATION_MS, easing = FastOutSlowInEasing))
        return enter togetherWith exit
    }

    /** 二级页面退栈动画 */
    fun popBackward(): ContentTransform {
        val enter = slideInHorizontally(
            animationSpec = tween(durationMillis = PUSH_DURATION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { -(it * 0.08f).toInt() }
        ) + fadeIn(animationSpec = tween(durationMillis = FADE_IN_DURATION_MS, easing = FastOutSlowInEasing))
        val exit = slideOutHorizontally(
            animationSpec = tween(durationMillis = PUSH_DURATION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { (it * 0.16f).toInt() }
        ) + fadeOut(animationSpec = tween(durationMillis = FADE_OUT_DURATION_MS, easing = FastOutSlowInEasing))
        return enter togetherWith exit
    }

    /** 根据进入/返回方向自动选择二级页面切换动画 */
    fun drillDown(forward: Boolean): ContentTransform =
        if (forward) pushForward() else popBackward()

    /** 同级 Tab 左右切换动画（底部导航 Tab、分类内顶部 Tab 等） */
    fun peerTab(targetIndex: Int, initialIndex: Int): ContentTransform {
        val direction = if (targetIndex >= initialIndex) 1 else -1
        val enter = slideInHorizontally(
            animationSpec = tween(durationMillis = TAB_DURATION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { direction * (it * 0.06f).toInt() }
        ) + fadeIn(animationSpec = tween(durationMillis = TAB_DURATION_MS, easing = FastOutSlowInEasing))
        val exit = slideOutHorizontally(
            animationSpec = tween(durationMillis = TAB_DURATION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { -direction * (it * 0.06f).toInt() }
        ) + fadeOut(animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing))
        return enter togetherWith exit
    }

    /** 适配 AnimatedContent<Int> 的便捷写法 */
    fun AnimatedContentTransitionScope<Int>.peerTabTransform(): ContentTransform =
        peerTab(targetState, initialState)
}
