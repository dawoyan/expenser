package com.davoyans.expenser.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.davoyans.expenser.domain.model.*
import com.davoyans.expenser.util.MoneyFormatter
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class ChartEntry(val id: String, val label: String, val value: Long)

private val chartColors = listOf(
    Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFF44336), Color(0xFFFF9800),
    Color(0xFF9C27B0), Color(0xFF00BCD4), Color(0xFFCDDC39), Color(0xFF795548)
)

private val monthTitleFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(vm: ReportsViewModel) {
    val state by vm.state.collectAsState()
    val drillDown by vm.drillDown.collectAsState()
    var showMonthPicker by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.prevMonth() }) { Icon(Icons.Default.ChevronLeft, null) }
                    Text(
                        text = state.yearMonth.format(monthTitleFormatter),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showMonthPicker = true }
                    )
                    IconButton(onClick = { vm.nextMonth() }) { Icon(Icons.Default.ChevronRight, null) }
                }
            })
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            // Currency filter chips: "All" + each active currency
            LazyRow(
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = state.selectedCurrencyCode == null,
                        onClick = { vm.selectCurrencyCode(null) },
                        label = { Text("All") }
                    )
                }
                items(state.availableCurrencies) { cur ->
                    FilterChip(
                        selected = state.selectedCurrencyCode == cur.code,
                        onClick = { vm.selectCurrencyCode(cur.code) },
                        label = { Text(cur.code) }
                    )
                }
            }
            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 80.dp)) {
                    item {
                        if (state.selectedCurrencyCode == null) {
                            AllCurrencySummaryCard(state.summary)
                        } else {
                            SingleCurrencySummaryCard(state.summary, state.selectedCurrencyCode!!)
                        }
                    }
                    // Safe-to-spend card
                    state.safeToSpend?.let { sts ->
                        item { SafeToSpendCard(sts) }
                    }
                    // Unusual spending warnings
                    if (state.unusualWarnings.isNotEmpty()) {
                        item { SectionTitle("Unusual Spending") }
                        items(state.unusualWarnings) { w -> UnusualWarningRow(w) }
                    }
                    if (state.categoryStats.isNotEmpty()) {
                        item { SectionTitle("By Category") }
                        if (state.selectedCurrencyCode != null) {
                            item { DonutChartCard(state.categoryStats.map { it.category.name to it.totalMinor }) }
                            items(state.categoryStats) { stat ->
                                val budget = state.budgetProgress.firstOrNull { it.categoryId == stat.category.id && it.currencyCode == state.selectedCurrencyCode }
                                StatRow(stat.category.name, stat.totalMinor, state.summary.totalMinor, state.selectedCurrencyCode!!, budget = budget, onClick = { vm.drillDownCategory(stat.category.id, stat.category.name) })
                            }
                        } else {
                            item { DonutChartCard(state.categoryStats.map { it.category.name to it.count.toLong() }) }
                            if (state.categoryTotals.isNotEmpty()) {
                                items(state.categoryTotals) { totals ->
                                    CategoryTotalsRow(totals, onClick = { vm.drillDownCategory(totals.category.id, totals.category.name) })
                                }
                            } else {
                                items(state.categoryStats) { stat ->
                                    CountRow(stat.category.name, stat.count, onClick = { vm.drillDownCategory(stat.category.id, stat.category.name) })
                                }
                            }
                        }
                    }
                    // Budget progress bars (if there are budgets not already shown inline)
                    val standalonebudgets = state.budgetProgress.filter { bp ->
                        state.selectedCurrencyCode == null || bp.currencyCode != state.selectedCurrencyCode
                    }
                    if (standalonebudgets.isNotEmpty()) {
                        item { SectionTitle("Budgets") }
                        items(standalonebudgets) { bp -> BudgetProgressRow(bp) }
                    }
                    if (state.placeStats.isNotEmpty()) {
                        item { SectionTitle("By Place") }
                        if (state.selectedCurrencyCode != null) {
                            item { HBarChartCard(state.placeStats.take(8).map { ChartEntry(it.place.id, it.place.name, it.totalMinor) }, state.selectedCurrencyCode!!) { e -> vm.drillDownPlace(e.id, e.label) } }
                        } else {
                            item { HBarChartCard(state.placeStats.take(8).map { ChartEntry(it.place.id, it.place.name, it.count.toLong()) }, null) { e -> vm.drillDownPlace(e.id, e.label) } }
                        }
                    }
                    if (state.sourceStats.isNotEmpty()) {
                        item { SectionTitle("By Money Source") }
                        items(state.sourceStats) { stat ->
                            StatRow(stat.moneySource.name, stat.totalMinor, state.summary.totalMinor, state.selectedCurrencyCode ?: "AMD", onClick = { vm.drillDownSource(stat.moneySource.id, stat.moneySource.name) })
                        }
                    }
                    if (state.dailyTotals.isNotEmpty()) {
                        item { SectionTitle("Last 30 Days") }
                        item { DailyLineChartCard(state.dailyTotals) }
                    }
                    // Previous month comparison
                    if (state.prevMonthComparison.isNotEmpty()) {
                        item { SectionTitle("vs Previous Month") }
                        items(state.prevMonthComparison) { cc -> PrevMonthRow(cc) }
                    }
                }
            }
        }
    }

    if (showMonthPicker) {
        MonthPickerDialog(
            current = state.yearMonth,
            onConfirm = { ym -> vm.setYearMonth(ym); showMonthPicker = false },
            onDismiss = { showMonthPicker = false }
        )
    }

    drillDown?.let { ds ->
        DrillDownSheet(ds, onDismiss = { vm.clearDrillDown() })
    }
}

@Composable
private fun AllCurrencySummaryCard(summary: PeriodSummary) {
    Card(Modifier.fillMaxWidth().padding(12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Totals by Currency", style = MaterialTheme.typography.labelMedium)
            if (summary.perCurrency.isEmpty()) {
                Text("No expenses this month", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                summary.perCurrency.forEach { (code, total) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(code, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(MoneyFormatter.formatRaw(total, code), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("${summary.count} transactions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SingleCurrencySummaryCard(summary: PeriodSummary, currencyCode: String) {
    Card(Modifier.fillMaxWidth().padding(12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Total Spent", style = MaterialTheme.typography.labelMedium)
            Text(MoneyFormatter.formatRaw(summary.totalMinor, currencyCode), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("${summary.count} transactions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (summary.perCurrency.size > 1) {
                Spacer(Modifier.height(4.dp))
                Text("Other currencies this month:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                summary.perCurrency.filter { it.first != currencyCode }.forEach { (code, total) ->
                    Text("$code  ${MoneyFormatter.formatRaw(total, code)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun StatRow(label: String, value: Long, total: Long, currencyCode: String, budget: BudgetProgress? = null, onClick: () -> Unit = {}) {
    val fraction = if (total > 0) value.toFloat() / total.toFloat() else 0f
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { fraction }, Modifier.fillMaxWidth().height(4.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(MoneyFormatter.formatRaw(value, currencyCode), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Default.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (budget != null) {
            val budgetFraction = budget.percent / 100f
            val budgetColor = when {
                budget.isOver -> MaterialTheme.colorScheme.error
                budget.isWarning -> Color(0xFFF57F17)
                else -> Color(0xFF4CAF50)
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { budgetFraction },
                    modifier = Modifier.weight(1f).height(3.dp),
                    color = budgetColor,
                    trackColor = budgetColor.copy(alpha = 0.2f)
                )
                Text(
                    "${budget.percent}% of ${MoneyFormatter.formatRaw(budget.limitMinor, budget.currencyCode)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = budgetColor
                )
            }
        }
    }
}

@Composable
private fun SafeToSpendCard(sts: SafeToSpendInfo) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (sts.isOverBudget) MaterialTheme.colorScheme.errorContainer
                            else Color(0xFF1B5E20).copy(alpha = 0.12f)
        )
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                if (sts.isOverBudget) Icons.Default.TrendingDown else Icons.Default.Savings,
                null,
                Modifier.size(28.dp),
                tint = if (sts.isOverBudget) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
            )
            Column {
                if (sts.isOverBudget) {
                    Text("Over budget", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    Text(
                        "Over by ${MoneyFormatter.formatRaw(sts.overBudgetByMinor, sts.currencyCode)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text("Recommended daily: 0 ${sts.currencyCode}", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Safe to spend today", style = MaterialTheme.typography.labelSmall)
                    Text(
                        MoneyFormatter.formatRaw(sts.dailyAmountMinor, sts.currencyCode),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4CAF50)
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetProgressRow(bp: BudgetProgress) {
    val budgetColor = when {
        bp.isOver -> MaterialTheme.colorScheme.error
        bp.isWarning -> Color(0xFFF57F17)
        else -> Color(0xFF4CAF50)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                bp.categoryIcon?.let { Text(it) }
                Text(bp.categoryName, style = MaterialTheme.typography.bodyMedium)
                if (bp.isOver) {
                    Icon(Icons.Default.Warning, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                }
            }
            Text(
                "${MoneyFormatter.formatRaw(bp.spentMinor, bp.currencyCode)} / ${MoneyFormatter.formatRaw(bp.limitMinor, bp.currencyCode)}",
                style = MaterialTheme.typography.bodySmall,
                color = budgetColor,
                fontWeight = FontWeight.SemiBold
            )
        }
        LinearProgressIndicator(
            progress = { (bp.percent / 100f).coerceAtMost(1f) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp),
            color = budgetColor,
            trackColor = budgetColor.copy(alpha = 0.18f)
        )
        Text("${bp.percent}% used", style = MaterialTheme.typography.labelSmall, color = budgetColor)
    }
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

@Composable
private fun UnusualWarningRow(w: UnusualWarning) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.TrendingUp, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
            Column(Modifier.weight(1f)) {
                val iconPart = w.categoryIcon?.let { "$it " } ?: ""
                Text(
                    "${iconPart}${w.categoryName} is ${w.increasePercent}% higher than usual",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "This month: ${MoneyFormatter.formatRaw(w.currentMinor, w.currencyCode)}  ·  Avg: ${MoneyFormatter.formatRaw(w.avgMinor, w.currencyCode)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun PrevMonthRow(cc: CategoryComparison) {
    val diffColor = if (cc.isUp) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
    val diffIcon = if (cc.isUp) Icons.Default.TrendingUp else Icons.Default.TrendingDown
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            cc.categoryIcon?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(cc.categoryName, style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(diffIcon, null, Modifier.size(16.dp), tint = diffColor)
            val sign = if (cc.isUp) "+" else ""
            Text(
                "$sign${MoneyFormatter.formatRaw(kotlin.math.abs(cc.diffMinor), cc.currencyCode)}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = diffColor
            )
        }
    }
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

@Composable
private fun CountRow(label: String, count: Int, onClick: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$count expenses", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Default.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CategoryTotalsRow(totals: CategoryTotals, onClick: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                totals.category.icon?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Text(totals.category.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${totals.count} exp.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(Icons.Default.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        totals.byCurrency.forEach { (code, amount) ->
            Row(Modifier.fillMaxWidth().padding(start = if (totals.category.icon != null) 28.dp else 0.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(code, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(MoneyFormatter.formatRaw(amount, code), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

@Composable
private fun DonutChartCard(data: List<Pair<String, Long>>) {
    if (data.isEmpty()) return
    val total = data.sumOf { it.second }.toFloat()
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(120.dp)) {
                var startAngle = -90f
                data.forEachIndexed { i, (_, v) ->
                    val sweep = if (total > 0) (v / total) * 360f else 0f
                    drawArc(color = chartColors[i % chartColors.size], startAngle = startAngle, sweepAngle = sweep, useCenter = false, topLeft = Offset(size.width * 0.1f, size.height * 0.1f), size = Size(size.width * 0.8f, size.height * 0.8f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.2f))
                    startAngle += sweep
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                data.take(5).forEachIndexed { i, (label, _) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Canvas(Modifier.size(10.dp)) { drawCircle(chartColors[i % chartColors.size]) }
                        Text(label, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun HBarChartCard(data: List<ChartEntry>, currencyCode: String?, onItemClick: (ChartEntry) -> Unit = {}) {
    if (data.isEmpty()) return
    val max = data.maxOf { it.value }.toFloat()
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            data.forEachIndexed { i, entry ->
                Row(
                    Modifier.fillMaxWidth().clickable { onItemClick(entry) }.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(entry.label, Modifier.width(90.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    LinearProgressIndicator(progress = { if (max > 0) entry.value / max else 0f }, Modifier.weight(1f).height(12.dp), color = chartColors[i % chartColors.size])
                    Text(if (currencyCode != null) MoneyFormatter.formatRaw(entry.value, currencyCode) else "${entry.value}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Default.ChevronRight, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DailyLineChartCard(data: List<DailyTotal>) {
    if (data.isEmpty()) return
    val max = data.maxOf { it.totalMinor }.toFloat()
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 8.dp, vertical = 12.dp)) {
            if (data.size < 2) {
                drawCircle(Color(0xFF4CAF50), 4.dp.toPx(), Offset(size.width / 2, size.height / 2))
                return@Canvas
            }
            val stepX = size.width / (data.size - 1).toFloat()
            val chartH = size.height * 0.88f

            // Month segment backgrounds
            var segStartIdx = 0
            var segMonth = data.first().date.monthValue
            data.forEachIndexed { i, day ->
                val isLast = i == data.size - 1
                if (day.date.monthValue != segMonth || isLast) {
                    val segEndIdx = if (isLast && day.date.monthValue == segMonth) i else i - 1
                    if (segMonth % 2 == 0) {
                        drawRect(
                            color = Color(0x0F000000),
                            topLeft = Offset(segStartIdx * stepX, 0f),
                            size = Size((segEndIdx - segStartIdx + 1) * stepX, size.height)
                        )
                    }
                    if (!isLast) { segStartIdx = i; segMonth = day.date.monthValue }
                }
            }

            val points = data.mapIndexed { i, day ->
                Offset(i * stepX, size.height - (if (max > 0) (day.totalMinor / max) * chartH else 0f))
            }

            // Fill under line
            val fillPath = Path().apply {
                moveTo(points.first().x, size.height)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, size.height)
                close()
            }
            drawPath(fillPath, color = Color(0xFF4CAF50).copy(alpha = 0.15f))

            // Line
            for (i in 0 until points.size - 1) {
                drawLine(Color(0xFF4CAF50), points[i], points[i + 1], strokeWidth = 2.dp.toPx())
            }

            // Dots
            points.forEach { pt ->
                drawCircle(Color.White, 3.dp.toPx(), pt)
                drawCircle(Color(0xFF4CAF50), 2.dp.toPx(), pt)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrillDownSheet(state: DrillDownState, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            Text(state.title, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            HorizontalDivider()
            when {
                state.isLoading -> Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.expenses.isEmpty() -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { Text("No expenses", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else -> LazyColumn {
                    items(state.expenses, key = { it.id }) { expense -> DrillDownExpenseRow(expense) }
                    item { Spacer(Modifier.height(32.dp)) }
                }
            }
        }
    }
}

@Composable
private fun DrillDownExpenseRow(expense: Expense) {
    val dt = expense.expenseDateTime.atZone(ZoneId.systemDefault())
    ListItem(
        leadingContent = {
            Column(Modifier.width(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(dt.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(dt.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                expense.category?.icon?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(expense.category?.name ?: "—", style = MaterialTheme.typography.bodyMedium)
                expense.place?.let { Text("· ${it.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        supportingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                expense.subcategory?.let { Text(it.name, style = MaterialTheme.typography.bodySmall) }
                expense.moneySource?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (!expense.note.isNullOrBlank()) Text("\"${expense.note}\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(MoneyFormatter.format(expense.amountMinor, expense.currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(expense.currency.code, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
    HorizontalDivider(Modifier.padding(start = 60.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthPickerDialog(
    current: YearMonth,
    onConfirm: (YearMonth) -> Unit,
    onDismiss: () -> Unit
) {
    var year by remember { mutableIntStateOf(current.year) }
    var month by remember { mutableIntStateOf(current.monthValue) }
    val monthNames = listOf("January","February","March","April","May","June","July","August","September","October","November","December")
    var monthExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Month") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = { year-- }) { Icon(Icons.Default.ChevronLeft, null) }
                    Text(year.toString(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { year++ }) { Icon(Icons.Default.ChevronRight, null) }
                }
                ExposedDropdownMenuBox(expanded = monthExpanded, onExpandedChange = { monthExpanded = it }) {
                    OutlinedTextField(
                        value = monthNames[month - 1],
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Month") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(monthExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(expanded = monthExpanded, onDismissRequest = { monthExpanded = false }) {
                        monthNames.forEachIndexed { i, name ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { month = i + 1; monthExpanded = false })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(YearMonth.of(year, month)) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
