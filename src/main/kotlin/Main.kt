import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess
import java.io.PrintStream
import java.nio.charset.StandardCharsets

// ========================= МОДЕЛЬ ДАННЫХ =========================

enum class Priority(val value: Int, val display: String) {
    LOW(1, "Низкий"),
    MEDIUM(2, "Средний"),
    HIGH(3, "Высокий"),
    URGENT(4, "Срочный"),
    CRITICAL(5, "Критический");

    companion object {
        fun fromInt(value: Int): Priority? = values().find { it.value == value }
    }
}

data class Task(
    val id: Int,
    val title: String,
    val description: String,
    val priority: Priority,
    val isDone: Boolean,
    val createdAt: LocalDateTime
)

// ========================= РЕПОЗИТОРИЙ =========================

class TaskRepository {
    private val tasks = mutableListOf<Task>()
    private var nextId = 1

    fun addTask(title: String, description: String, priority: Priority): Task {
        val task = Task(
            id = nextId,
            title = title,
            description = description,
            priority = priority,
            isDone = false,
            createdAt = LocalDateTime.now()
        )
        tasks.add(task)
        nextId++
        return task
    }

    fun getAllTasks(): List<Task> = tasks.toList()

    fun findById(id: Int): Task? = tasks.find { it.id == id }

    fun updateTask(
        id: Int,
        title: String?,
        description: String?,
        priority: Priority?,
        isDone: Boolean?
    ): Boolean {
        val index = tasks.indexOfFirst { it.id == id }
        if (index == -1) return false
        val old = tasks[index]
        tasks[index] = Task(
            id = old.id,
            title = title ?: old.title,
            description = description ?: old.description,
            priority = priority ?: old.priority,
            isDone = isDone ?: old.isDone,
            createdAt = old.createdAt
        )
        return true
    }

    fun deleteTask(id: Int): Boolean = tasks.removeIf { it.id == id }

    fun searchTasks(
        titleContains: String?,
        priority: Priority?,
        isDone: Boolean?
    ): List<Task> {
        return tasks.filter { task ->
            (titleContains == null || task.title.contains(titleContains, ignoreCase = true)) &&
                    (priority == null || task.priority == priority) &&
                    (isDone == null || task.isDone == isDone)
        }
    }

    fun getSortedTasks(by: SortBy, ascending: Boolean): List<Task> {
        val sorted = when (by) {
            SortBy.DATE -> tasks.sortedBy { it.createdAt }
            SortBy.PRIORITY -> tasks.sortedBy { it.priority.value }
            SortBy.TITLE -> tasks.sortedBy { it.title.lowercase() }
        }
        return if (ascending) sorted else sorted.reversed()
    }

    fun markMultipleDone(ids: List<Int>): Int {
        var count = 0
        ids.forEach { id ->
            val task = findById(id)
            if (task != null && !task.isDone) {
                updateTask(id, null, null, null, true)
                count++
            }
        }
        return count
    }

    fun saveToFile(fileName: String): Boolean {
        return try {
            val json = JsonHelper.tasksToJson(tasks)
            File(fileName).writeText(json)
            true
        } catch (e: Exception) {
            ErrorLogger.log("Ошибка сохранения в $fileName", e)
            false
        }
    }

    fun loadFromFile(fileName: String): Boolean {
        return try {
            val file = File(fileName)
            if (!file.exists()) return false
            val content = file.readText()
            val loadedTasks = JsonHelper.jsonToTasks(content)
            if (loadedTasks.isNotEmpty()) {
                tasks.clear()
                tasks.addAll(loadedTasks)
                nextId = (tasks.maxOfOrNull { it.id } ?: 0) + 1
            }
            true
        } catch (e: Exception) {
            ErrorLogger.log("Ошибка загрузки из $fileName", e)
            false
        }
    }
}

enum class SortBy { DATE, PRIORITY, TITLE }

// ========================= РАБОТА С JSON =========================

object JsonHelper {
    private val formatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun tasksToJson(tasks: List<Task>): String {
        val taskStrings = tasks.joinToString(",\n") { taskToJson(it) }
        return "[\n$taskStrings\n]"
    }

    private fun taskToJson(task: Task): String {
        return """
            {
              "id": ${task.id},
              "title": "${escapeJson(task.title)}",
              "description": "${escapeJson(task.description)}",
              "priority": ${task.priority.value},
              "isDone": ${task.isDone},
              "createdAt": "${task.createdAt.format(formatter)}"
            }
        """.trimIndent()
    }

    fun jsonToTasks(json: String): List<Task> {
        val result = mutableListOf<Task>()
        val regex = Regex("""\{[^}]*\}""")
        regex.findAll(json).forEach { match ->
            val obj = match.value
            try {
                val id = extractInt(obj, "id")
                val title = extractString(obj, "title")
                val description = extractString(obj, "description")
                val priorityVal = extractInt(obj, "priority")
                val isDone = extractBoolean(obj, "isDone")
                val createdAtStr = extractString(obj, "createdAt")
                val priority = Priority.fromInt(priorityVal) ?: return@forEach
                val createdAt = LocalDateTime.parse(createdAtStr, formatter)
                result.add(Task(id, title, description, priority, isDone, createdAt))
            } catch (e: Exception) {
                ErrorLogger.log("Ошибка парсинга JSON: $obj", e)
            }
        }
        return result
    }

    private fun extractInt(obj: String, key: String): Int {
        val regex = Regex("""$key\s*:\s*(\d+)""")
        return regex.find(obj)?.groupValues?.get(1)?.toInt() ?: error("$key not found")
    }

    private fun extractString(obj: String, key: String): String {
        val regex = Regex("""$key\s*:\s*"([^"]*)"""")
        return regex.find(obj)?.groupValues?.get(1)?.replace("\\\"", "\"") ?: ""
    }

    private fun extractBoolean(obj: String, key: String): Boolean {
        val regex = Regex("""$key\s*:\s*(true|false)""")
        return regex.find(obj)?.groupValues?.get(1)?.toBoolean() ?: false
    }

    private fun escapeJson(str: String): String {
        return str.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}

// ========================= ЛОГИРОВАНИЕ ОШИБОК =========================

object ErrorLogger {
    private val logFile = File("error.log")
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun log(message: String, throwable: Throwable? = null) {
        val timestamp = LocalDateTime.now().format(formatter)
        val sb = StringBuilder("[$timestamp] $message")
        if (throwable != null) {
            sb.append("\n  Exception: ${throwable.javaClass.simpleName}: ${throwable.message}")
            throwable.stackTrace.take(3).forEach { sb.append("\n    at $it") }
        }
        sb.append("\n")
        logFile.appendText(sb.toString())
        println("⚠️ Ошибка записана в error.log")
    }
}

// ========================= ФОРМАТИРОВАНИЕ ТАБЛИЦЫ =========================

object TableFormatter {
    private const val ID_WIDTH = 4
    private const val TITLE_WIDTH = 22
    private const val DESC_WIDTH = 28
    private const val PRIORITY_WIDTH = 12
    private const val DONE_WIDTH = 6
    private const val DATE_WIDTH = 20

    fun format(tasks: List<Task>): String {
        if (tasks.isEmpty()) return "📭 Задач нет."

        val header = buildString {
            append("ID".padEnd(ID_WIDTH))
            append("Название".padEnd(TITLE_WIDTH))
            append("Описание".padEnd(DESC_WIDTH))
            append("Приоритет".padEnd(PRIORITY_WIDTH))
            append("Готово".padEnd(DONE_WIDTH))
            append("Дата создания".padEnd(DATE_WIDTH))
        }
        val separator = "-".repeat(header.length)
        val rows = tasks.joinToString("\n") { task ->
            buildString {
                append(task.id.toString().padEnd(ID_WIDTH))
                append(task.title.take(TITLE_WIDTH - 1).padEnd(TITLE_WIDTH))
                append(task.description.take(DESC_WIDTH - 1).padEnd(DESC_WIDTH))
                append(task.priority.display.padEnd(PRIORITY_WIDTH))
                append(if (task.isDone) "✅" else "❌".padEnd(DONE_WIDTH))
                append(task.createdAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")).padEnd(DATE_WIDTH))
            }
        }
        return "$header\n$separator\n$rows"
    }
}

// ========================= МЕНЮ (КОНТРОЛЛЕР) =========================

class MenuController(private val repository: TaskRepository) {
    private val scanner = java.util.Scanner(System.`in`)

    fun start() {
        while (true) {
            printMenu()
            when (readInt("Выберите: ", 0, 9)) {
                1 -> createTask()
                2 -> showAllTasks()
                3 -> searchTasks()
                4 -> editTask()
                5 -> deleteTask()
                6 -> sortTasks()
                7 -> saveToFile()
                8 -> loadFromFile()
                9 -> markMultipleDone()
                0 -> {
                    println("До свидания!")
                    exitProcess(0)
                }
                else -> println("Неверный ввод.")
            }
        }
    }

    private fun printMenu() {
        println("\n" + "=".repeat(56))
        println("|                 МЕНЕДЖЕР ЗАДАЧ                      |")
        println("=".repeat(56))
        println("1. Создать задачу")
        println("2. Показать все задачи")
        println("3. Найти задачу")
        println("4. Редактировать задачу")
        println("5. Удалить задачу")
        println("6. Сортировка")
        println("7. Сохранить в файл (JSON)")
        println("8. Загрузить из файла (JSON)")
        println("9. Отметить несколько задач как выполненные")
        println("0. Выход")
        println("=".repeat(56))
    }

    private fun createTask() {
        println("\nСоздание задачи")
        val title = readNonEmpty("Название: ")
        val description = readString("Описание: ")
        val priority = readPriority("Приоритет (1-5): ")
        val task = repository.addTask(title, description, priority)
        println("✅ Задача создана с ID ${task.id}")
    }

    private fun showAllTasks() {
        println("\nВсе задачи:")
        println(TableFormatter.format(repository.getAllTasks()))
    }

    private fun searchTasks() {
        println("\nПоиск (оставьте пустым, чтобы не учитывать)")
        val title = readString("Название содержит: ").takeIf { it.isNotBlank() }
        val priority = readOptionalPriority("Приоритет (1-5): ")
        val done = readOptionalDone("Выполнена? (да/нет): ")
        val results = repository.searchTasks(title, priority, done)
        println(TableFormatter.format(results))
    }

    private fun editTask() {
        println("\nРедактирование задачи")
        val id = readInt("ID задачи: ")  // теперь работает благодаря значениям по умолчанию
        val task = repository.findById(id)
        if (task == null) {
            println("Задача не найдена.")
            return
        }
        println("Текущие данные:")
        println(TableFormatter.format(listOf(task)))
        println("Оставьте поле пустым, чтобы не менять.")
        val newTitle = readString("Новое название (${task.title}): ").takeIf { it.isNotBlank() }
        val newDesc = readString("Новое описание (${task.description}): ").takeIf { it.isNotBlank() }
        val newPriority = readOptionalPriority("Новый приоритет: ")
        val newDone = readOptionalDone("Выполнена? (да/нет): ")
        if (repository.updateTask(id, newTitle, newDesc, newPriority, newDone)) {
            println("✅ Задача обновлена.")
        } else {
            println("Ошибка обновления.")
        }
    }

    private fun deleteTask() {
        println("\nУдаление задачи")
        val id = readInt("ID задачи: ")
        val task = repository.findById(id)
        if (task == null) {
            println("Задача не найдена.")
            return
        }
        println(TableFormatter.format(listOf(task)))
        val confirm = readString("Удалить? (y/n): ").lowercase()
        if (confirm == "y" || confirm == "yes") {
            if (repository.deleteTask(id)) println("✅ Удалено.") else println("Ошибка удаления.")
        } else {
            println("Отменено.")
        }
    }

    private fun sortTasks() {
        println("\nСортировка:")
        println("1. По дате создания")
        println("2. По приоритету")
        println("3. По названию")
        val sortChoice = readInt("Выберите (1-3): ", 1, 3)
        val by = when (sortChoice) {
            1 -> SortBy.DATE
            2 -> SortBy.PRIORITY
            else -> SortBy.TITLE
        }
        println("1. По возрастанию\n2. По убыванию")
        val orderChoice = readInt("Порядок: ", 1, 2)
        val ascending = orderChoice == 1
        val sorted = repository.getSortedTasks(by, ascending)
        println(TableFormatter.format(sorted))
    }

    private fun saveToFile() {
        println("\nСохранение в JSON")
        val fileName = readString("Имя файла (по умолчанию tasks.json): ").takeIf { it.isNotBlank() } ?: "tasks.json"
        if (repository.saveToFile(fileName)) {
            println("✅ Сохранено в $fileName")
        } else {
            println("Ошибка сохранения.")
        }
    }

    private fun loadFromFile() {
        println("\nЗагрузка из JSON")
        val fileName = readString("Имя файла (по умолчанию tasks.json): ").takeIf { it.isNotBlank() } ?: "tasks.json"
        if (repository.loadFromFile(fileName)) {
            println("✅ Загружено из $fileName")
        } else {
            println("Ошибка загрузки. Файл не найден или повреждён.")
        }
    }

    private fun markMultipleDone() {
        println("\nОтметка нескольких задач как выполненных")
        val undone = repository.getAllTasks().filter { !it.isDone }
        if (undone.isEmpty()) {
            println("Нет незавершённых задач.")
            return
        }
        println("Незавершённые задачи:")
        println(TableFormatter.format(undone))
        val input = readString("Введите ID через запятую (например, 1,3,5): ")
        val ids = input.split(",").mapNotNull { it.trim().toIntOrNull() }
        if (ids.isEmpty()) {
            println("Неверный ввод.")
            return
        }
        val updated = repository.markMultipleDone(ids)
        println("✅ Отмечено как выполненные: $updated задач(и)")
    }

    // ----- Вспомогательные методы ввода с защитой -----
    private fun readString(prompt: String): String {
        print(prompt)
        return scanner.nextLine().trim()
    }

    private fun readNonEmpty(prompt: String): String {
        while (true) {
            val input = readString(prompt)
            if (input.isNotBlank()) return input
            println("Поле не может быть пустым.")
        }
    }

    // Основная функция ввода числа — теперь с параметрами по умолчанию
    private fun readInt(prompt: String, min: Int = Int.MIN_VALUE, max: Int = Int.MAX_VALUE): Int {
        while (true) {
            val input = readString(prompt)
            val value = input.toIntOrNull()
            if (value != null && value in min..max) return value
            println("Введите целое число от $min до $max.")
        }
    }

    private fun readPriority(prompt: String): Priority {
        while (true) {
            val value = readInt(prompt, 1, 5)
            Priority.fromInt(value)?.let { return it }
            println("Неверный приоритет.")
        }
    }

    private fun readOptionalPriority(prompt: String): Priority? {
        val input = readString(prompt)
        if (input.isBlank()) return null
        val value = input.toIntOrNull()
        return if (value != null && value in 1..5) Priority.fromInt(value) else null
    }

    private fun readOptionalDone(prompt: String): Boolean? {
        val input = readString(prompt).lowercase()
        return when (input) {
            "да", "yes", "y", "true", "1" -> true
            "нет", "no", "n", "false", "0" -> false
            "" -> null
            else -> {
                println("Неверный ввод, оставляю как есть.")
                null
            }
        }
    }
}

// ========================= ТОЧКА ВХОДА =========================

fun main() {

    System.setOut(PrintStream(System.out, true, StandardCharsets.UTF_8))
    val repository = TaskRepository()
    val controller = MenuController(repository)
    controller.start()
}