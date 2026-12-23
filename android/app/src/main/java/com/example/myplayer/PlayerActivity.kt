    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isLocked && equalizerPanel.visibility != View.VISIBLE) {
            scaleGestureDetector?.onTouchEvent(ev)
            if (scaleGestureDetector?.isInProgress != true) {
                gestureDetector?.onTouchEvent(ev)
            }
            if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_CANCEL) {
                if (pendingSeekMs >= 0L) {
                    player?.seekTo(pendingSeekMs)
                    pendingSeekMs = -1L
                }
                handler.removeCallbacks(hideBarsRunnable)
                handler.postDelayed(hideBarsRunnable, 600)
            }
        }
        return super.dispatchTouchEvent(ev)
    }
