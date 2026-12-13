package dev.octoshrimpy.quik.interactor

import dev.octoshrimpy.quik.manager.ShortcutManager
import dev.octoshrimpy.quik.repository.ConversationRepository
import io.reactivex.Flowable
import javax.inject.Inject

class MarkUntrashed @Inject constructor(
    private val conversationRepo: ConversationRepository,
    private val shortcutManager: ShortcutManager,
    private val updateBadge: UpdateBadge
) : Interactor<List<Long>>() {

    override fun buildObservable(params: List<Long>): Flowable<*> {
        return Flowable.just(params)
            .doOnNext { threadIds -> conversationRepo.markUntrashed(threadIds) }
            .doOnNext { shortcutManager.updateShortcuts() }
            .flatMap { updateBadge.buildObservable(Unit) }
    }

}
