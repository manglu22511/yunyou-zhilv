/**
 * v-lazy-render 指令
 * 使用 Intersection Observer API 实现元素进入视口后才触发渲染
 *
 * 用法：
 *   <div v-lazy-render="(visible) => (shouldRender = visible)">...</div>
 *
 * 当被绑定元素进入视口（threshold 0.1）时，调用绑定的值（回调）并传入 true，
 * 随后停止观察该元素（仅触发一次）。若浏览器不支持 IntersectionObserver，
 * 则直接触发回调。
 */
export const vLazyRender = {
  mounted(el, binding) {
    // 浏览器不支持 IntersectionObserver：直接触发
    if (!('IntersectionObserver' in window)) {
      binding.value?.(true)
      return
    }

    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            binding.value?.(true)
            observer.unobserve(el)
          }
        })
      },
      { threshold: 0.1, rootMargin: '50px' },
    )

    observer.observe(el)
    el._lazyObserver = observer
  },
  unmounted(el) {
    if (el._lazyObserver) {
      el._lazyObserver.disconnect()
      delete el._lazyObserver
    }
  },
}
