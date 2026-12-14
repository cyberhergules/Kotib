package uz.pat.kotib.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface KotibDao {

    // ---------- Harajatlar ----------
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExpense(e: Expense): Long

    @Update
    suspend fun updateExpense(e: Expense)

    @Delete
    suspend fun deleteExpense(e: Expense)

    /** Bir xil to'lov SMS va bank ilovasidan ikki marta kelmasligi uchun */
    @Query("SELECT * FROM expenses WHERE amount = :amount AND isIncome = :isIncome AND timestamp BETWEEN :fromTs AND :toTs LIMIT 1")
    suspend fun findSimilar(amount: Long, isIncome: Boolean, fromTs: Long, toTs: Long): Expense?

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun expense(id: Long): Expense?

    @Query("SELECT * FROM expenses WHERE timestamp >= :fromTs AND timestamp < :toTs ORDER BY timestamp DESC")
    fun expenses(fromTs: Long, toTs: Long): Flow<List<Expense>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE isIncome = 0 AND timestamp >= :fromTs AND timestamp < :toTs")
    suspend fun sumExpenses(fromTs: Long, toTs: Long): Long

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE isIncome = 0 AND timestamp >= :fromTs AND timestamp < :toTs")
    fun sumExpensesFlow(fromTs: Long, toTs: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE isIncome = 1 AND timestamp >= :fromTs AND timestamp < :toTs")
    fun sumIncomeFlow(fromTs: Long, toTs: Long): Flow<Long>

    @Query("SELECT category, SUM(amount) AS total FROM expenses WHERE isIncome = 0 AND timestamp >= :fromTs AND timestamp < :toTs GROUP BY category ORDER BY total DESC")
    fun categorySums(fromTs: Long, toTs: Long): Flow<List<CatSum>>

    @Query("SELECT COUNT(*) FROM expenses WHERE category IS NULL AND isIncome = 0")
    fun uncategorizedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM expenses WHERE category IS NULL AND isIncome = 0")
    suspend fun uncategorizedCountNow(): Int

    @Query("SELECT * FROM expenses WHERE category IS NULL AND isIncome = 0 ORDER BY timestamp DESC")
    fun uncategorized(): Flow<List<Expense>>

    @Query("UPDATE expenses SET category = :cat WHERE id = :id")
    suspend fun setCategory(id: Long, cat: String)

    @Query("UPDATE expenses SET category = :cat WHERE merchant = :merchant AND category IS NULL AND isIncome = 0")
    suspend fun categorizeMerchant(merchant: String, cat: String)

    /** Eng ko'p ishlatilgan kategoriyalar (vidjet tugmalari uchun) */
    @Query("SELECT category FROM expenses WHERE category IS NOT NULL AND isIncome = 0 AND timestamp >= :since GROUP BY category ORDER BY COUNT(*) DESC LIMIT :limit")
    suspend fun topCategories(since: Long, limit: Int): List<String>

    // ---------- Kategoriyalar ----------
    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    fun categories(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    suspend fun categoriesNow(): List<Category>

    @Upsert
    suspend fun upsertCategory(c: Category)

    @Delete
    suspend fun deleteCategory(c: Category)

    // ---------- Do'kon qoidalari ----------
    @Query("SELECT * FROM merchant_rules ORDER BY merchant")
    fun rules(): Flow<List<MerchantRule>>

    @Delete
    suspend fun deleteRule(r: MerchantRule)

    @Query("DELETE FROM merchant_rules")
    suspend fun clearRules()

    @Query("DELETE FROM expenses WHERE source IN ('SMS', 'APP', 'STMT') AND timestamp < :before")
    suspend fun deleteAutoExpensesBefore(before: Long): Int

    @Query("SELECT * FROM merchant_rules WHERE merchant = :merchant")
    suspend fun ruleFor(merchant: String): MerchantRule?

    @Upsert
    suspend fun upsertRule(r: MerchantRule)

    // ---------- Ilova limitlari ----------
    @Query("SELECT * FROM app_limits ORDER BY label")
    fun limits(): Flow<List<AppLimit>>

    @Query("SELECT * FROM app_limits")
    suspend fun limitsNow(): List<AppLimit>

    @Upsert
    suspend fun upsertLimit(l: AppLimit)

    @Delete
    suspend fun deleteLimit(l: AppLimit)

    // ---------- Joy eslatmalari ----------
    @Query("SELECT * FROM place_reminders ORDER BY id DESC")
    fun places(): Flow<List<PlaceReminder>>

    @Query("SELECT * FROM place_reminders WHERE active = 1")
    suspend fun activePlacesNow(): List<PlaceReminder>

    @Query("SELECT * FROM place_reminders WHERE id = :id")
    suspend fun place(id: Long): PlaceReminder?

    @Upsert
    suspend fun upsertPlace(p: PlaceReminder): Long

    @Delete
    suspend fun deletePlace(p: PlaceReminder)

    // ---------- Qo'shimcha ish kunlari ----------
    @Query("SELECT * FROM work_days WHERE date >= :fromDate AND date < :toDate ORDER BY date")
    fun workDays(fromDate: String, toDate: String): Flow<List<WorkDay>>

    @Upsert
    suspend fun upsertWorkDay(w: WorkDay)

    @Delete
    suspend fun deleteWorkDay(w: WorkDay)

    @Query("SELECT * FROM work_days WHERE date >= :fromDate AND date < :toDate ORDER BY date")
    suspend fun workDaysNow(fromDate: String, toDate: String): List<WorkDay>

    // ---------- Qarzlar ----------
    @Query("SELECT * FROM debts ORDER BY timestamp DESC")
    fun debts(): Flow<List<Debt>>

    @Insert
    suspend fun insertDebt(d: Debt): Long

    @Delete
    suspend fun deleteDebt(d: Debt)

    // ---------- Ish yo'li (taksi) ----------
    @Query("SELECT * FROM work_trips WHERE timestamp >= :fromTs AND timestamp < :toTs ORDER BY timestamp DESC")
    fun trips(fromTs: Long, toTs: Long): Flow<List<WorkTrip>>

    @Query("SELECT * FROM work_trips WHERE timestamp >= :fromTs AND timestamp < :toTs ORDER BY timestamp")
    suspend fun tripsNow(fromTs: Long, toTs: Long): List<WorkTrip>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM work_trips WHERE compensated = 0")
    fun pendingCompensation(): Flow<Long>

    @Query("SELECT * FROM work_trips WHERE id = :id")
    suspend fun trip(id: Long): WorkTrip?

    @Upsert
    suspend fun upsertTrip(t: WorkTrip): Long

    @Delete
    suspend fun deleteTrip(t: WorkTrip)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpenseById(id: Long)

    // ---------- Vazifalar ----------
    @Query("SELECT * FROM tasks WHERE date >= :fromDate AND date < :toDate ORDER BY date, time")
    fun tasksBetween(fromDate: String, toDate: String): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE date = :date ORDER BY done, time, id")
    fun tasksOn(date: String): Flow<List<Task>>

    @Query(
        "SELECT * FROM tasks WHERE done = 0 ORDER BY CASE WHEN date IS NULL THEN 1 ELSE 0 END, date, " +
            "CASE WHEN time IS NULL THEN 1 ELSE 0 END, time, priority DESC, id",
    )
    fun openTasks(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE done = 1 ORDER BY id DESC LIMIT 100")
    fun doneTasks(): Flow<List<Task>>

    @Query("SELECT DISTINCT project FROM tasks WHERE project != '' ORDER BY project")
    fun projects(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM tasks WHERE done = 0 AND date IS NOT NULL AND date <= :today")
    suspend fun dueTaskCount(today: String): Int

    @Query("SELECT * FROM tasks WHERE done = 0 AND date IS NOT NULL AND date <= :today ORDER BY date, time, priority DESC")
    fun dueTasks(today: String): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE date = :today AND done = 1")
    fun doneOn(today: String): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE date IS NULL ORDER BY done, id DESC")
    fun tasksNoDate(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE done = 0 AND date IS NOT NULL AND time IS NOT NULL AND date >= :fromDate")
    suspend fun upcomingTimedTasks(fromDate: String): List<Task>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun task(id: Long): Task?

    /** Kechagi (bajarilmay qolgan) har kungi vazifalar — bugunga ko'chiriladi */
    @Query("SELECT * FROM tasks WHERE done = 0 AND repeat IN ('DAILY', 'WORKDAYS') AND date IS NOT NULL AND date < :today")
    suspend fun staleRoutines(today: String): List<Task>

    @Upsert
    suspend fun upsertTask(t: Task): Long

    @Delete
    suspend fun deleteTask(t: Task)

    @Query("UPDATE tasks SET done = :done, updatedAt = :ts WHERE id = :id")
    suspend fun setTaskDone(id: Long, done: Boolean, ts: Long = System.currentTimeMillis())

    @Query("SELECT * FROM tasks WHERE updatedAt > :since OR files != filesSynced")
    suspend fun dirtyTasks(since: Long): List<Task>

    @Query("SELECT * FROM tasks WHERE notionId = :nid LIMIT 1")
    suspend fun taskByNotion(nid: String): Task?

    @Query("SELECT * FROM tasks WHERE notionId IS NOT NULL")
    suspend fun syncedTasks(): List<Task>

    @Query("UPDATE tasks SET notionId = :nid WHERE id = :id")
    suspend fun setNotionId(id: Long, nid: String)

    /** Fayl hali biror vazifaga biriktirilganmi */
    @Query("SELECT COUNT(*) FROM tasks WHERE files LIKE '%' || :path || '%'")
    suspend fun tasksUsingFile(path: String): Int

    @Query("UPDATE tasks SET filesSynced = :files WHERE id = :id")
    suspend fun setTaskFilesSynced(id: Long, files: String)

    // ---------- Manzillar va yurgan joylar ----------
    @Query("SELECT * FROM saved_places ORDER BY kind, name")
    fun savedPlaces(): Flow<List<SavedPlace>>

    @Query("SELECT * FROM saved_places")
    suspend fun savedPlacesNow(): List<SavedPlace>

    @Insert
    suspend fun insertSavedPlace(p: SavedPlace): Long

    @Delete
    suspend fun deleteSavedPlace(p: SavedPlace)

    @Update
    suspend fun updateSavedPlace(p: SavedPlace)

    @Query("UPDATE saved_places SET lastSeen = :t WHERE id IN (:ids)")
    suspend fun touchPlaces(ids: List<Long>, t: Long)

    /** Yangi qo'shilgan manzil uchun tarixdan oxirgi bo'lgan vaqt (~1 km) */
    @Query("SELECT MAX(`end`) FROM visits WHERE ABS(lat - :lat) < 0.009 AND ABS(lng - :lng) < 0.012")
    suspend fun lastVisitNear(lat: Double, lng: Double): Long?

    @Query("SELECT * FROM visits ORDER BY start DESC LIMIT 1")
    suspend fun lastVisit(): Visit?

    @Insert
    suspend fun insertVisit(v: Visit): Long

    @Query("UPDATE visits SET `end` = :end WHERE id = :id")
    suspend fun extendVisit(id: Long, end: Long)

    @Query("SELECT * FROM visits WHERE `end` >= :from ORDER BY start DESC")
    fun visitsSince(from: Long): Flow<List<Visit>>

    @Query("SELECT * FROM visits WHERE start < :to AND `end` >= :from ORDER BY start")
    fun visitsBetween(from: Long, to: Long): Flow<List<Visit>>

    @Query("SELECT COUNT(*) FROM visits")
    fun visitCount(): Flow<Int>

    // ---------- Ovozli buyruqlar ----------
    @Insert
    suspend fun insertVoice(v: VoiceNote): Long

    @Update
    suspend fun updateVoice(v: VoiceNote)

    @Delete
    suspend fun deleteVoice(v: VoiceNote)

    @Query("SELECT * FROM voice_notes WHERE id = :id")
    suspend fun voice(id: Long): VoiceNote?

    @Query("SELECT * FROM voice_notes WHERE status = 'PENDING' ORDER BY createdAt")
    suspend fun pendingVoices(): List<VoiceNote>

    /** Kutayotgan, tushunilmagan va oxirgi kunlarda qo'shilganlar */
    @Query("SELECT * FROM voice_notes WHERE status != 'DONE' OR createdAt > :since ORDER BY createdAt DESC")
    fun voicesFlow(since: Long): Flow<List<VoiceNote>>

    @Query("SELECT * FROM voice_notes WHERE status = 'DONE' AND createdAt < :before")
    suspend fun oldVoices(before: Long): List<VoiceNote>

    // ---------- Dam olish / ish kunlari belgilari ----------
    @Query("SELECT * FROM day_marks")
    fun dayMarks(): Flow<List<DayMark>>

    @Query("SELECT * FROM day_marks")
    suspend fun dayMarksNow(): List<DayMark>

    @Upsert
    suspend fun upsertDayMark(m: DayMark)

    @Query("DELETE FROM day_marks WHERE date = :date")
    suspend fun deleteDayMark(date: String)

    // ---------- Budilnik ----------
    @Query("SELECT * FROM alarms ORDER BY hour, minute")
    fun alarms(): Flow<List<Alarm>>

    @Query("SELECT * FROM alarms")
    suspend fun alarmsNow(): List<Alarm>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun alarm(id: Long): Alarm?

    @Upsert
    suspend fun upsertAlarm(a: Alarm): Long

    @Delete
    suspend fun deleteAlarm(a: Alarm)

    // ---------- Har kungi odatlar ----------
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY CASE WHEN time IS NULL THEN 1 ELSE 0 END, time, id")
    fun habits(): Flow<List<Habit>>

    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY CASE WHEN time IS NULL THEN 1 ELSE 0 END, time, id")
    suspend fun habitsNow(): List<Habit>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun habit(id: Long): Habit?

    @Upsert
    suspend fun upsertHabit(h: Habit): Long

    @Query("UPDATE habits SET archived = 1 WHERE id = :id")
    suspend fun archiveHabit(id: Long)

    @Query("SELECT * FROM habit_checks WHERE date >= :from AND date < :to")
    fun checksBetween(from: String, to: String): Flow<List<HabitCheck>>

    @Query("SELECT * FROM habit_checks WHERE date >= :from AND date < :to")
    suspend fun checksBetweenNow(from: String, to: String): List<HabitCheck>

    @Query("SELECT COUNT(*) FROM habit_checks WHERE habitId = :id AND date = :date")
    suspend fun isChecked(id: Long, date: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCheck(c: HabitCheck)

    @Query("DELETE FROM habit_checks WHERE habitId = :id AND date = :date")
    suspend fun deleteCheck(id: Long, date: String)

    /** Eski usulda "har kuni" deb yozilgan vazifalar (odatga aylantirish uchun) */
    @Query("SELECT * FROM tasks WHERE repeat IN ('DAILY', 'WORKDAYS')")
    suspend fun routineTasks(): List<Task>

    // ---------- Notion sinxronlash (harajat, qarz, qo'shimcha ish, odatlar) ----------
    @Query("SELECT * FROM expenses WHERE notionId IS NULL OR updatedAt > :since")
    suspend fun dirtyExpenses(since: Long): List<Expense>

    @Query("SELECT * FROM expenses WHERE notionId = :nid LIMIT 1")
    suspend fun expenseByNotion(nid: String): Expense?

    @Query("UPDATE expenses SET notionId = :nid, updatedAt = :ts WHERE id = :id")
    suspend fun setExpenseNotion(id: Long, nid: String, ts: Long)

    @Query("SELECT * FROM debts WHERE notionId IS NULL OR updatedAt > :since")
    suspend fun dirtyDebts(since: Long): List<Debt>

    @Query("SELECT * FROM debts WHERE notionId = :nid LIMIT 1")
    suspend fun debtByNotion(nid: String): Debt?

    @Query("UPDATE debts SET notionId = :nid, updatedAt = :ts WHERE id = :id")
    suspend fun setDebtNotion(id: Long, nid: String, ts: Long)

    @Update
    suspend fun updateDebt(d: Debt)

    @Query("SELECT * FROM work_days WHERE notionId IS NULL OR updatedAt > :since")
    suspend fun dirtyWorkDays(since: Long): List<WorkDay>

    @Query("SELECT * FROM work_days WHERE date = :date")
    suspend fun workDay(date: String): WorkDay?

    @Query("SELECT * FROM work_days WHERE notionId = :nid LIMIT 1")
    suspend fun workDayByNotion(nid: String): WorkDay?

    @Query("UPDATE work_days SET notionId = :nid, updatedAt = :ts WHERE date = :date")
    suspend fun setWorkDayNotion(date: String, nid: String, ts: Long)

    @Query("SELECT * FROM habits WHERE notionId IS NULL OR updatedAt > :since")
    suspend fun dirtyHabits(since: Long): List<Habit>

    @Query("SELECT * FROM habits WHERE notionId = :nid LIMIT 1")
    suspend fun habitByNotion(nid: String): Habit?

    @Query("UPDATE habits SET notionId = :nid, updatedAt = :ts WHERE id = :id")
    suspend fun setHabitNotion(id: Long, nid: String, ts: Long)

    @Query("SELECT * FROM habit_checks WHERE notionId IS NULL OR updatedAt > :since")
    suspend fun dirtyChecks(since: Long): List<HabitCheck>

    @Query("SELECT * FROM habit_checks WHERE notionId = :nid LIMIT 1")
    suspend fun checkByNotion(nid: String): HabitCheck?

    @Query("SELECT * FROM habit_checks WHERE habitId = :habitId AND date = :date")
    suspend fun check(habitId: Long, date: String): HabitCheck?

    @Query("UPDATE habit_checks SET notionId = :nid, updatedAt = :ts WHERE habitId = :habitId AND date = :date")
    suspend fun setCheckNotion(habitId: Long, date: String, nid: String, ts: Long)

    @Query("SELECT notionId FROM sync_deleted")
    suspend fun deletedNotionIds(): List<String>

    @Query("DELETE FROM sync_deleted WHERE notionId = :nid")
    suspend fun clearDeleted(nid: String)

    // ---------- Ish yo'li sinxronlash ----------
    @Query("SELECT * FROM work_trips WHERE notionId IS NULL OR updatedAt > :since")
    suspend fun dirtyTrips(since: Long): List<WorkTrip>

    @Query("SELECT * FROM work_trips WHERE notionId = :nid LIMIT 1")
    suspend fun tripByNotion(nid: String): WorkTrip?

    @Query("UPDATE work_trips SET notionId = :nid, imagesSynced = :images, updatedAt = :ts WHERE id = :id")
    suspend fun setTripNotion(id: Long, nid: String, images: String, ts: Long)

    @Query("UPDATE work_trips SET compensated = :c, compensatedAt = :at, updatedAt = :ts WHERE id = :id")
    suspend fun setTripCompensatedRemote(id: Long, c: Boolean, at: Long?, ts: Long)
}
