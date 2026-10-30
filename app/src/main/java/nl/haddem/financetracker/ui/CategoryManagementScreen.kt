package nl.haddem.financetracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.CategoryColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryManagementScreen(
    categories: List<Category>,
    onAddCategory: (String, Boolean, Int) -> Unit,
    onUpdateCategoryColor: (Category, Int) -> Unit,
    onDeleteCategory: (Category) -> Unit,
    onBack: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var newCategoryIsIncome by remember { mutableStateOf(false) }
    var newCategoryColor by remember {
        mutableIntStateOf(CategoryColors.nextUnused(categories.map { it.colorArgb }))
    }
    var categoryToDelete by remember { mutableStateOf<Category?>(null) }
    var categoryForColor by remember { mutableStateOf<Category?>(null) }

    val expenseCategories = categories.filter { !it.isIncome }
    val incomeCategories = categories.filter { it.isIncome }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Categorieën beheren") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Terug")
                }
            },
            actions = {
                IconButton(onClick = {
                    newCategoryColor = CategoryColors.nextUnused(categories.map { it.colorArgb })
                    showAddDialog = true
                }) {
                    Icon(Icons.Default.Add, contentDescription = "Categorie toevoegen")
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                Text(
                    text = "Uitgaven",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            items(expenseCategories, key = { it.id }) { category ->
                CategoryItem(
                    category = category,
                    onColorClick = { categoryForColor = category },
                    onDelete = { categoryToDelete = category }
                )
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Inkomsten",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            items(incomeCategories, key = { it.id }) { category ->
                CategoryItem(
                    category = category,
                    onColorClick = { categoryForColor = category },
                    onDelete = { categoryToDelete = category }
                )
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Nieuwe categorie") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        label = { Text("Naam") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !newCategoryIsIncome,
                            onClick = { newCategoryIsIncome = false },
                            label = { Text("Uitgave") }
                        )
                        FilterChip(
                            selected = newCategoryIsIncome,
                            onClick = { newCategoryIsIncome = true },
                            label = { Text("Inkomst") }
                        )
                    }
                    Text("Kleur", style = MaterialTheme.typography.labelLarge)
                    CategoryColorRow(
                        selected = newCategoryColor,
                        onSelect = { newCategoryColor = it }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddCategory(newCategoryName, newCategoryIsIncome, newCategoryColor)
                        newCategoryName = ""
                        showAddDialog = false
                    },
                    enabled = newCategoryName.isNotBlank()
                ) {
                    Text("Toevoegen")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Annuleren")
                }
            }
        )
    }

    if (categoryForColor != null) {
        val current = categoryForColor!!
        AlertDialog(
            onDismissRequest = { categoryForColor = null },
            title = { Text("Kleur voor ${current.name}") },
            text = {
                CategoryColorRow(
                    selected = current.colorArgb,
                    onSelect = {
                        onUpdateCategoryColor(current, it)
                        categoryForColor = null
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { categoryForColor = null }) {
                    Text("Sluiten")
                }
            }
        )
    }

    if (categoryToDelete != null) {
        AlertDialog(
            onDismissRequest = { categoryToDelete = null },
            title = { Text("Categorie verwijderen") },
            text = { Text("Weet je zeker dat je \"${categoryToDelete?.name}\" wilt verwijderen?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        categoryToDelete?.let { onDeleteCategory(it) }
                        categoryToDelete = null
                    }
                ) {
                    Text("Verwijderen", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { categoryToDelete = null }) {
                    Text("Annuleren")
                }
            }
        )
    }
}

@Composable
private fun CategoryColorRow(
    selected: Int,
    onSelect: (Int) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        items(CategoryColors.palette) { argb ->
            val selectedBorder = if (argb == selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                Color.Transparent
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(2.dp, selectedBorder, CircleShape)
                    .clickable { onSelect(argb) }
            )
        }
    }
}

@Composable
fun CategoryItem(
    category: Category,
    onColorClick: () -> Unit,
    onDelete: () -> Unit
) {
    val canDelete = category.name != "Overig"
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = appCardColors()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(category.colorArgb))
                        .clickable(onClick = onColorClick)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = category.name,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.clickable(onClick = onColorClick)
                )
            }
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Verwijderen",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
