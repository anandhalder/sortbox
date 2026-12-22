package app.sortbox.sms.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.sortbox.core.MoneyOverrides
import app.sortbox.core.SpendCategory
import app.sortbox.core.Transaction
import app.sortbox.sms.insights.formatRupees
import app.sortbox.sms.ui.chrome.AppAlertDialog
import app.sortbox.sms.ui.tr

/** The categories a transaction can be put in: any for money spent, only two for money received. */
private fun choicesFor(transaction: Transaction): List<SpendCategory> =
    if (transaction.direction == Transaction.Direction.DEBIT) {
        SpendCategory.entries.toList()
    } else {
        listOf(SpendCategory.OWN_TRANSFER, SpendCategory.OTHER)
    }

/**
 * Change what one transaction is, or what every payment to its payee is. Tapping a category
 * applies it at once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryDialog(
    entry: MoneyEntry,
    overrides: MoneyOverrides,
    rules: MoneyRulesStore,
    onOpenText: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tx = entry.transaction
    val payee = tx.counterparty?.takeIf { it.isNotBlank() }
    val rule = overrides.ruleFor(tx.counterparty)
    var forAll by remember { mutableStateOf(false) }

    fun choose(category: SpendCategory) {
        rules.update { o ->
            if (forAll && payee != null) {
                o.withRule(payee, category).withTransaction(entry.key, null)
            } else {
                o.withTransaction(entry.key, category)
            }
        }
        onDismiss()
    }

    val guessedTransfer = entry.isOwnTransfer && !entry.setByUser &&
        entry.transferPartner != null && rule?.category != SpendCategory.OWN_TRANSFER
    val rejectedTransfer = entry.key in overrides.notTransfers

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(payee ?: tx.bank) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    formatRupees(tx.amount) + " · " + tr(entry.category.label) + " · " + when {
                        entry.setByUser -> tr("set by you")
                        rule != null && !(tx.direction == Transaction.Direction.CREDIT && rule.category != SpendCategory.OWN_TRANSFER) ->
                            "rule “${rule.match}”"
                        guessedTransfer -> tr("matched with a transfer on another account")
                        else -> tr("automatic")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("category_current"),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choicesFor(tx).forEach { c ->
                        FilterChip(
                            selected = c == entry.category,
                            onClick = { choose(c) },
                            label = { Text(tr(c.label)) },
                            modifier = Modifier.testTag("category_${c.name}"),
                        )
                    }
                }
                if (payee != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Do this for every payment to “$payee”",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = forAll, onCheckedChange = { forAll = it }, modifier = Modifier.testTag("category_for_all"))
                    }
                }
                if (guessedTransfer) {
                    TextButton(
                        onClick = {
                            rules.update { it.withNotTransfer(listOfNotNull(entry.key, entry.transferPartner), true) }
                            onDismiss()
                        },
                        modifier = Modifier.testTag("not_a_transfer"),
                    ) { Text(tr("This is not a transfer")) }
                }
                if (entry.setByUser || rejectedTransfer) {
                    TextButton(
                        onClick = {
                            rules.update {
                                it.withTransaction(entry.key, null)
                                    .withNotTransfer(listOfNotNull(entry.key, entry.transferPartner), false)
                            }
                            onDismiss()
                        },
                        modifier = Modifier.testTag("category_reset"),
                    ) { Text(tr("Back to automatic")) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onOpenText) { Text(tr("Open text")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}

/** The user's payee rules: see them, remove them, and add one without waiting for a transaction. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RulesDialog(overrides: MoneyOverrides, rules: MoneyRulesStore, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(SpendCategory.FOOD) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Category rules")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "A rule puts every payment whose payee contains the text into a category, including past ones. " +
                        "A category you set on a single transaction always wins.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (overrides.rules.isEmpty()) {
                    Text("No rules yet.", style = MaterialTheme.typography.bodyMedium)
                }
                overrides.rules.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().testTag("rule_row")) {
                        Text("“${r.match}” → ${tr(r.category.label)}", modifier = Modifier.weight(1f))
                        TextButton(onClick = { rules.update { it.withoutRule(r.match) } }) { Text(tr("Remove")) }
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(tr("Payee contains")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("rule_text"),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpendCategory.entries.forEach { c ->
                        FilterChip(
                            selected = c == category,
                            onClick = { category = c },
                            label = { Text(tr(c.label)) },
                            modifier = Modifier.testTag("rule_${c.name}"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { rules.update { it.withRule(text, category) }; text = "" },
                modifier = Modifier.testTag("rule_add"),
            ) { Text(tr("Add rule")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Done")) } },
    )
}
