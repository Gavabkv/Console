package ru.aspia.console.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.aspia.console.PasswordPrompt
import ru.aspia.console.addressbook.AddressBook
import ru.aspia.console.addressbook.AddressBookParser
import ru.aspia.console.addressbook.GroupNode
import ru.aspia.console.addressbook.ResolvedComputer

private sealed class BookRow {
    abstract val key: String
    data class GroupRow(
        override val key: String,
        val path: String,
        val name: String,
        val comment: String,
        val computerCount: Int
    ) : BookRow()

    data class ComputerRow(
        override val key: String,
        val resolved: ResolvedComputer
    ) : BookRow()
}

private fun countComputers(group: GroupNode): Int {
    var count = group.computers.size
    for (child in group.groups) count += countComputers(child)
    return count
}

private fun hasHostIdComputers(group: GroupNode): Boolean {
    if (group.computers.any { c -> c.address.isNotEmpty() && c.address.all { it.isDigit() } }) return true
    return group.groups.any { hasHostIdComputers(it) }
}

private fun buildRows(
    group: GroupNode,
    path: String,
    chain: List<GroupNode>,
    collapsed: Set<String>,
    out: MutableList<BookRow>
) {
    val newChain = chain + group
    group.computers.forEachIndexed { index, computer ->
        val resolved = AddressBookParser.resolve(computer, newChain)
        out.add(
            BookRow.ComputerRow(
                key = "$path/c$index/${computer.address}/${computer.name}",
                resolved = resolved
            )
        )
    }
    group.groups.forEachIndexed { index, child ->
        val childPath = "$path/g$index"
        out.add(
            BookRow.GroupRow(
                key = childPath,
                path = childPath,
                name = child.name.ifEmpty { "Группа" },
                comment = child.comment,
                computerCount = countComputers(child)
            )
        )
        if (childPath !in collapsed) {
            buildRows(child, childPath, newChain, collapsed, out)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddressBookScreen(
    book: AddressBook?,
    loading: Boolean,
    error: String?,
    onOpenFile: () -> Unit,
    onDismissError: () -> Unit,
    onConnect: (ResolvedComputer) -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Консоль Aspia", fontWeight = FontWeight.SemiBold) },
                actions = {
                    TextButton(onClick = onOpenFile) {
                        Text(if (book == null) "Открыть" else "Сменить книгу")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            if (book == null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Откройте адресную книгу Aspia",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Поддерживаются файлы *.aab — как без пароля, так и зашифрованные мастер-паролем.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(28.dp))
                    Button(onClick = onOpenFile) {
                        Text("Открыть адресную книгу (*.aab)")
                    }
                }
            } else {
                BookContent(book = book, onConnect = onConnect)
            }
            if (loading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                )
            }
        }
    }

    if (error != null) {
        AlertDialog(
            onDismissRequest = onDismissError,
            title = { Text("Ошибка") },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = onDismissError) { Text("OK") }
            }
        )
    }
}

@Composable
private fun BookContent(book: AddressBook, onConnect: (ResolvedComputer) -> Unit) {
    var collapsed by remember(book) { mutableStateOf(setOf<String>()) }
    val rows = remember(book, collapsed) {
        val list = ArrayList<BookRow>()
        buildRows(book.root, "root", emptyList(), collapsed, list)
        list
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "header") {
            BookHeader(book)
        }
        items(rows, key = { it.key }) { row ->
            when (row) {
                is BookRow.GroupRow -> {
                    val isCollapsed = row.path in collapsed
                    GroupRowView(row, isCollapsed) {
                        collapsed = if (isCollapsed) collapsed - row.path else collapsed + row.path
                    }
                }
                is BookRow.ComputerRow -> {
                    ComputerRowView(row.resolved) { onConnect(row.resolved) }
                }
            }
        }
        item(key = "footer") {
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BookHeader(book: AddressBook) {
    val router = book.router
    val hostIdsWithoutRouter = router == null && hasHostIdComputers(book.root)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            book.name.ifEmpty { "Адресная книга" },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        if (router != null) {
            Text(
                "Роутер: ${router.address}:${router.port}  •  ${router.username}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        } else {
            Text(
                "Роутер не настроен — доступны только прямые подключения по адресу",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (hostIdsWithoutRouter) {
            Spacer(Modifier.height(4.dp))
            Text(
                "В книге есть компьютеры с ID, но роутер не настроен — подключение по ID недоступно.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
}

@Composable
private fun GroupRowView(row: BookRow.GroupRow, collapsed: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (collapsed) "▸" else "▾",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 16.sp,
            modifier = Modifier.width(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                row.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (row.comment.isNotEmpty()) {
                Text(
                    row.comment,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            row.computerCount.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}

@Composable
private fun ComputerRowView(computer: ResolvedComputer, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                computer.name.ifEmpty { computer.address },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            val addressText = if (computer.isHostId) {
                "ID: ${computer.address}"
            } else {
                "${computer.address}:${computer.port}"
            }
            Text(
                buildString {
                    append(addressText)
                    if (computer.username.isNotEmpty()) append("  •  ${computer.username}")
                },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (computer.comment.isNotEmpty()) {
                Text(
                    computer.comment.replace('\n', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                "Подключиться",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}

@Composable
fun PasswordDialog(
    prompt: PasswordPrompt,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit
) {
    var password by remember(prompt.fileName) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!prompt.loading) onCancel() },
        title = { Text("Пароль адресной книги") },
        text = {
            Column {
                Text(
                    "Файл «${prompt.fileName}» зашифрован. Введите мастер-пароль.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Пароль") },
                    singleLine = true,
                    enabled = !prompt.loading,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (prompt.error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        prompt.error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(password) },
                enabled = !prompt.loading && password.isNotEmpty()
            ) {
                if (prompt.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Открыть")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !prompt.loading) {
                Text("Отмена")
            }
        }
    )
}
