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

import android.net.Uri
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AlertDialog
import com.jakewharton.rxbinding2.view.clicks
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDisposable
import dev.octoshrimpy.quik.R
import dev.octoshrimpy.quik.common.base.QkController
import dev.octoshrimpy.quik.common.util.Colors
import dev.octoshrimpy.quik.common.util.QkActivityResultContracts
import dev.octoshrimpy.quik.common.util.extensions.setBackgroundTint
import dev.octoshrimpy.quik.common.util.extensions.setTint
import dev.octoshrimpy.quik.common.widget.PreferenceView
import dev.octoshrimpy.quik.databinding.MessageContentFiltersAddDialogBinding
import dev.octoshrimpy.quik.databinding.MessageContentFiltersControllerBinding
import dev.octoshrimpy.quik.injection.appComponent
import dev.octoshrimpy.quik.model.MessageContentFilterData
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import java.util.regex.PatternSyntaxException
import javax.inject.Inject

class MessageContentFiltersController : QkController<MessageContentFiltersControllerBinding, MessageContentFiltersView, MessageContentFiltersState,
        MessageContentFiltersPresenter>(), MessageContentFiltersView {

    @Inject override lateinit var presenter: MessageContentFiltersPresenter
    @Inject lateinit var colors: Colors

    private val adapter = MessageContentFiltersAdapter()
    private val saveFilterSubject: Subject<MessageContentFilterData> = PublishSubject.create()
    private val updateFilterSubject: Subject<Pair<Long, MessageContentFilterData>> = PublishSubject.create()
    private val optionsItemSubject: Subject<Int> = PublishSubject.create()
    private val importUrlSubject: Subject<String> = PublishSubject.create()
    private val importUriSubject: Subject<Uri> = PublishSubject.create()
    private val exportUriSubject: Subject<Uri> = PublishSubject.create()

    private var openDocumentLauncher: ActivityResultLauncher<QkActivityResultContracts.OpenDocumentParams>? = null
    private var createDocumentLauncher: ActivityResultLauncher<String>? = null

    init {
        appComponent.inject(this)
        retainViewMode = RetainViewMode.RETAIN_DETACH
    }

    override fun inflateBinding(inflater: android.view.LayoutInflater, container: android.view.ViewGroup): MessageContentFiltersControllerBinding =
        MessageContentFiltersControllerBinding.inflate(inflater, container, false)

    override fun onAttach(view: View) {
        super.onAttach(view)
        registerDocumentLaunchers()
        presenter.bindIntents(this)
        setTitle(R.string.message_content_filters_title)
        showBackButton(true)
        setHasOptionsMenu(true)
    }

    override fun onDetach(view: View) {
        unregisterDocumentLaunchers()
        super.onDetach(view)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)
        inflater.inflate(R.menu.message_content_filters, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.import_spam_rules, R.id.import_filters, R.id.export_filters -> {
                optionsItemSubject.onNext(item.itemId)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun registerDocumentLaunchers() {
        val registry = themedActivity?.activityResultRegistry ?: return
        if (openDocumentLauncher == null) {
            openDocumentLauncher = registry.register(
                "quik_filters_import",
                QkActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != Uri.EMPTY) {
                    importUriSubject.onNext(uri)
                }
            }
        }
        if (createDocumentLauncher == null) {
            createDocumentLauncher = registry.register(
                "quik_filters_export",
                QkActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                if (uri != Uri.EMPTY) {
                    exportUriSubject.onNext(uri)
                }
            }
        }
    }

    private fun unregisterDocumentLaunchers() {
        openDocumentLauncher?.unregister()
        openDocumentLauncher = null
        createDocumentLauncher?.unregister()
        createDocumentLauncher = null
    }

    override fun onViewCreated() {
        super.onViewCreated()
        binding.add.setBackgroundTint(colors.theme().theme)
        binding.add.setTint(colors.theme().textPrimary)
        adapter.emptyView = binding.empty
        binding.filters.adapter = adapter
    }

    override fun render(state: MessageContentFiltersState) {
        adapter.updateData(state.filters)
    }

    override fun removeFilter(): Observable<Long> = adapter.removeMessageContentFilter
    override fun editFilter(): Observable<Pair<Long, MessageContentFilterData>> = adapter.editMessageContentFilter
    override fun addFilter(): Observable<*> = binding.add.clicks()
    override fun saveFilter(): Observable<MessageContentFilterData> = saveFilterSubject
    override fun updateFilter(): Observable<Pair<Long, MessageContentFilterData>> = updateFilterSubject
    override fun optionsItemSelected(): Observable<Int> = optionsItemSubject
    override fun importFromUrl(): Observable<String> = importUrlSubject
    override fun importFromUri(): Observable<Uri> = importUriSubject
    override fun exportToUri(): Observable<Uri> = exportUriSubject

    override fun showAddDialog() {
        showFilterDialog(editTarget = null)
    }

    override fun showEditDialog(id: Long, filter: MessageContentFilterData) {
        showFilterDialog(editTarget = id to filter)
    }

    private fun showFilterDialog(editTarget: Pair<Long, MessageContentFilterData>?) {
        val layout = MessageContentFiltersAddDialogBinding.inflate(LayoutInflater.from(activity))
        val accentColor = colors.theme().theme
        layout.confirmCreate.setTextColor(accentColor)
        layout.loadExternalUrl.setTextColor(accentColor)

        if (editTarget != null) {
            val existing = editTarget.second
            layout.dialogTitle.setText(R.string.message_content_filters_dialog_edit_title)
            layout.confirmCreate.setText(R.string.button_save)
            layout.externalSection.visibility = View.GONE
            layout.input.setText(existing.value)
            layout.input.setSelection(existing.value.length)
            layout.regexp.checkbox?.isChecked = existing.isRegex
            layout.caseSensitivity.checkbox?.isChecked = existing.caseSensitive && !existing.isRegex
            layout.caseSensitivity.isEnabled = !existing.isRegex
            layout.contacts.checkbox?.isChecked = existing.includeContacts
        } else {
            layout.dialogTitle.setText(R.string.message_content_filters_dialog_title)
            layout.confirmCreate.setText(R.string.message_content_filters_dialog_create)
            layout.externalSection.visibility = View.VISIBLE
        }

        (0 until layout.addDialog.childCount)
            .map { index -> layout.addDialog.getChildAt(index) }
            .mapNotNull { view -> view as? PreferenceView }
            .map { preference -> preference.clicks().map { preference } }
            .let { Observable.merge(it) }
            .autoDisposable(scope())
            .subscribe { pref ->
                pref.checkbox?.let { it.isChecked = !it.isChecked }
                val regexChecked = layout.regexp.checkbox?.isChecked ?: false
                if (regexChecked) {
                    layout.caseSensitivity.checkbox?.isChecked = false
                }
                layout.caseSensitivity.isEnabled = !regexChecked
            }

        val dialog = AlertDialog.Builder(activity!!)
                .setView(layout.root)
                .create()

        layout.cancelCreate.setOnClickListener {
            dialog.dismiss()
        }

        layout.confirmCreate.setOnClickListener {
            var text = layout.input.text.toString()
            if (text.isBlank()) {
                dialog.dismiss()
                return@setOnClickListener
            }

            val regexChecked = layout.regexp.checkbox?.isChecked ?: false
            if (!regexChecked) {
                text = text.trim()
            } else {
                try {
                    Regex(text)
                } catch (e: PatternSyntaxException) {
                    layout.input.error =
                        activity?.getString(R.string.message_content_filters_invalid_regex)
                    return@setOnClickListener
                }
            }

            val filterData = MessageContentFilterData(
                text,
                (layout.caseSensitivity.checkbox?.isChecked == true) && !regexChecked,
                regexChecked,
                layout.contacts.checkbox?.isChecked == true
            )
            if (editTarget != null) {
                updateFilterSubject.onNext(editTarget.first to filterData)
            } else {
                saveFilterSubject.onNext(filterData)
            }
            dialog.dismiss()
        }

        layout.loadExternalUrl.setOnClickListener {
            val url = layout.externalUrlInput.text?.toString()?.trim().orEmpty()
            if (url.isEmpty() || (!url.startsWith("https://") && !url.startsWith("http://"))) {
                layout.externalUrlInput.error =
                    activity?.getString(R.string.message_content_filters_invalid_url)
                return@setOnClickListener
            }
            importUrlSubject.onNext(url)
            dialog.dismiss()
        }

        dialog.show()
    }

    override fun requestImportFile() {
        openDocumentLauncher?.launch(
            QkActivityResultContracts.OpenDocumentParams(
                mimeTypes = listOf("application/json", "text/plain", "application/octet-stream")
            )
        )
    }

    override fun requestExportFile(suggestedFileName: String) {
        createDocumentLauncher?.launch(suggestedFileName)
    }

    override fun showMessage(message: String) {
        activity?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() }
    }

}
