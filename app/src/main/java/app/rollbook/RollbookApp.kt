package app.rollbook

import android.app.Application
import app.rollbook.data.db.RollbookDatabase
import app.rollbook.meter.Locator
import app.rollbook.data.prefs.SettingsStore
import app.rollbook.data.repo.GearRepository
import app.rollbook.data.repo.RollRepository
import app.rollbook.data.repo.StockRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Hand-built dependencies. No DI framework: one object, created once, read by ViewModel factories. */
class AppContainer(app: Application) {
    val db: RollbookDatabase = RollbookDatabase.create(app)
    val settings = SettingsStore(app)
    val stocks = StockRepository(app, db)
    val gear = GearRepository(db)
    val rolls = RollRepository(db, settings)
    val locator = Locator(app)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

class RollbookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Off the main thread so a cold start stays fast; the stock list is only needed on New roll.
        container.appScope.launch(Dispatchers.IO) { container.stocks.seedIfNeeded() }
    }
}
