/*
 * Copyright (C) 2017 Moez Bhatti <moez.bhatti@gmail.com>
 *
 * This file is part of QKSMS.
 *
 * QKSMS is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * QKSMS is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with QKSMS.  If not, see <http://www.gnu.org/licenses/>.
 */
package dev.octoshrimpy.quik.feature.blocking.filters

import android.content.Context
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDisposable
import dev.octoshrimpy.quik.R
import dev.octoshrimpy.quik.common.base.QkPresenter
import dev.octoshrimpy.quik.model.MessageContentFilterImportResult
import dev.octoshrimpy.quik.repository.MessageContentFilterRepository
import io.reactivex.Single
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

class MessageContentFiltersPresenter @Inject constructor(
    private val context: Context,
    private val filterRepo: MessageContentFilterRepository,
) : QkPresenter<MessageContentFiltersView, MessageContentFiltersState>(
        MessageContentFiltersState(filters = filterRepo.getMessageContentFilters())
) {

    private fun handleImportSingle(
        view: MessageContentFiltersView,
        loader: () -> MessageContentFilterImportResult
    ): Single<MessageContentFilterImportResult> {
        return Single.fromCallable(loader)
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .doOnSuccess { result ->
                view.showMessage(
                    context.getString(
                        R.string.message_content_filters_import_summary,
                        result.added,
                        result.skippedDuplicates,
                        result.skippedInvalid
                    )
                )
            }
            .doOnError { err ->
                view.showMessage(
                    context.getString(
                        R.string.message_content_filters_import_error,
                        err.localizedMessage ?: err.javaClass.simpleName
                    )
                )
            }
            .onErrorReturnItem(MessageContentFilterImportResult())
    }

    override fun bindIntents(view: MessageContentFiltersView) {
        super.bindIntents(view)

        view.removeFilter()
            .observeOn(Schedulers.io())
            .doOnNext(filterRepo::removeFilter)
            .subscribeOn(Schedulers.io())
            .autoDisposable(view.scope())
            .subscribe()

        view.editFilter()
            .autoDisposable(view.scope())
            .subscribe { (id, filter) -> view.showEditDialog(id, filter) }

        view.addFilter()
            .autoDisposable(view.scope())
            .subscribe { view.showAddDialog() }

        view.saveFilter()
            .flatMapSingle { filterData ->
                Single.fromCallable { filterRepo.createFilter(filterData) }
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .doOnSuccess { created ->
                        if (!created) {
                            view.showMessage(context.getString(R.string.message_content_filters_duplicate))
                        }
                    }
                    .onErrorReturnItem(false)
            }
            .autoDisposable(view.scope())
            .subscribe()

        view.updateFilter()
            .flatMapSingle { (id, filterData) ->
                Single.fromCallable { filterRepo.updateFilter(id, filterData) }
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .doOnSuccess { updated ->
                        if (!updated) {
                            view.showMessage(context.getString(R.string.message_content_filters_duplicate))
                        }
                    }
                    .onErrorReturnItem(false)
            }
            .autoDisposable(view.scope())
            .subscribe()

        view.optionsItemSelected()
            .filter { itemId -> itemId == R.id.import_spam_rules }
            .doOnNext { view.showMessage(context.getString(R.string.message_content_filters_loading)) }
            .flatMapSingle {
                handleImportSingle(view) { filterRepo.importDefaultSpamFilters() }
            }
            .autoDisposable(view.scope())
            .subscribe()

        view.optionsItemSelected()
            .filter { itemId -> itemId != R.id.import_spam_rules }
            .autoDisposable(view.scope())
            .subscribe { itemId ->
                when (itemId) {
                    R.id.import_filters -> view.requestImportFile()
                    R.id.export_filters -> {
                        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                        view.requestExportFile("quik-filters-$date.json")
                    }
                }
            }

        view.importFromUrl()
            .filter { url -> url.isNotBlank() }
            .doOnNext { view.showMessage(context.getString(R.string.message_content_filters_loading)) }
            .flatMapSingle { url ->
                handleImportSingle(view) { filterRepo.importFiltersFromUrl(url) }
            }
            .autoDisposable(view.scope())
            .subscribe()

        view.importFromUri()
            .flatMapSingle { uri ->
                handleImportSingle(view) { filterRepo.importFiltersFromUri(uri) }
            }
            .autoDisposable(view.scope())
            .subscribe()

        view.exportToUri()
            .flatMapSingle { uri ->
                Single.fromCallable { filterRepo.exportFiltersToUri(uri) }
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .doOnSuccess { count ->
                        view.showMessage(
                            context.getString(R.string.message_content_filters_export_summary, count)
                        )
                    }
                    .doOnError { err ->
                        view.showMessage(
                            context.getString(
                                R.string.message_content_filters_export_error,
                                err.localizedMessage ?: err.javaClass.simpleName
                            )
                        )
                    }
                    .onErrorReturnItem(0)
            }
            .autoDisposable(view.scope())
            .subscribe()
    }

}
