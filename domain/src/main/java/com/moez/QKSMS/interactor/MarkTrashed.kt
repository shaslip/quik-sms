package dev.octoshrimpy.quik.interactor

import dev.octoshrimpy.quik.manager.NotificationManager
import dev.octoshrimpy.quik.manager.ShortcutManager
import dev.octoshrimpy.quik.repository.ConversationRepository
import io.reactivex.Flowable
import javax.inject.Inject

class MarkTrashed @Inject constructor(
    private val conversationRepo: ConversationRepository,
    private val notificationManager: NotificationManager,
    private val shortcutManager: ShortcutManager,
    private val updateBadge: UpdateBadge
) : Interactor<List<Long>>() {

    override fun buildObservable(params: List<Long>): Flowable<*> {
        return Flowable.just(params.toLongArray())
            .doOnNext { threadIds -> conversationRepo.markTrashed(*threadIds) }
            .doOnNext { threadIds -> threadIds.forEach(notificationManager::update) }
            .doOnNext { shortcutManager.updateShortcuts() }
            .flatMap { updateBadge.buildObservable(Unit) }
    }

}
