# Задача для ИИ-сборщика: собрать .jar Fabric-мода (Minecraft Java 26.3)

Цель: получить рабочий `build/libs/aibot-0.2.0.jar` (НЕ `-sources.jar`). Если сборка падает, исправляй исходники и пересобирай, пока jar не соберётся. В конце верни: итоговый jar, список всех внесённых правок (файл, что и почему).

## Окружение
- Java Edition **26.3** (версионирование без "1."; игра НЕ обфусцирована, маппинги официальные Mojang, Yarn и intermediary не использовать).
- **JDK 25** (обязательно), **Gradle 9.5.1**, Fabric Loader **0.19.5**, Fabric API **0.161.0+26.3**, Fabric Loom **1.17-SNAPSHOT** (id плагина `net.fabricmc.fabric-loom`, не `fabric-loom`).
- В 26.x: `remapJar` нет, используется `jar`; зависимости через `implementation`, не `modImplementation`.
- Нужен доступ в сеть: maven.fabricmc.net, repo.maven.apache.org, services.gradle.org, plugins.gradle.org, libraries.minecraft.net, piston-meta.mojang.com, piston-data.mojang.com, resources.download.minecraft.net.

## Шаги
1. Проверь `java -version` (должен быть 25). Если нет, поставь JDK 25 (Temurin).
2. В корне проекта нет gradle wrapper. Сгенерируй: `gradle wrapper --gradle-version 9.5.1` (или скачай Gradle 9.5.1 вручную).
3. `./gradlew build` (Windows: `gradlew.bat build`).
4. При ошибках сверяйся с официальными источниками: docs.fabricmc.net (раздел Porting to 26.x), примером fabric-example-mod для 26.3, Fabric API Porting Guide. Версии не выдумывай, проверяй по официальным источникам.
5. Результат: `build/libs/aibot-0.2.0.jar`.

## Что делает мод (этап 2: автономный ИИ)
Бот-игрок (настоящий ServerPlayer) + автономный "мозг" в пакете `dev.aibot.ai` (без LLM): A*-навигация, добыча, крафт без GUI
(рецепты зашиты в `Recipes.java`), бой, еда, печь, ночное убежище, подземные вылазки за рудой, автореспавн
и автозапуск ботов из `config/aibot-roster.txt`. Планировщик `Brain.java` stateless: решает по инвентарю и миру.

Дополнительные места, где вероятны ошибки компиляции/поведения в 26.3 (чинить по реальным сигнатурам, поведение сохранять):
- `ai/Scan.isNight`: `ServerLevel.getDayTime()`; в 26.x система времени менялась (если метода нет, найти замену, править только эту функцию).
- `bot/BotPlayer`, `BotManager`: `getGameProfile().name()` (иначе `getName()`); `getInventory().getSelectedSlot()/setSelectedSlot`.
- `ai/EatTask`: `gameMode.useItem(player, level, stack, hand)`, `bot.canEat(false)`, `isUsingItem()`.
- `ai/Inv`: `DataComponents.FOOD`, `ItemStack.getDestroySpeed(BlockState)`.
- `ai/Recipes`: `setItemSlot(EquipmentSlot, ItemStack)` (в BotPlayer через `getItemBySlot`).
- `ai/FurnaceTask`: `AbstractFurnaceBlockEntity` (getItem/setItem слоты 0 вход, 1 топливо, 2 выход).
- `ai/ExploreTask`: `ServerLevel.getHeight(Heightmap.Types, x, z)`; `ai/SurfaceTask`/`Brain`: `Level.canSeeSky(BlockPos)`.
- `ai/MineTask`: `ClipContext(Vec3, Vec3, Block, Fluid, Entity)`, `ServerLevel.clip`.
- `ai/PlaceNearTask`, `ShelterTask`: `BlockState.canBeReplaced()`, `isFaceSturdy(level,pos,Direction)`.
- `ai/Brain`: типы мобов через `EntityType.*` и `MobCategory.MONSTER` (намеренно не импортируются классы мобов: пакеты менялись).
- Вместо `javac`-ошибок про неизвестный метод: найди аналог в Mojang-маппингах 26.3, не выдумывай.

## Что делает мод (база)
Бот-игрок: настоящий `ServerPlayer` без клиента (как fake player в Carpet), управляется командами `/aibot ...`. Файлы:
- `bot/BotPlayer.java`: сам бот (ходьба через zza/xxa, прыжок, взгляд, добыча блока, установка, атака).
- `bot/BotConnection.java` + `mixin/ConnectionAccessor.java`: фейковое соединение (пакеты выбрасываются, канал EmbeddedChannel).
- `bot/BotCommand.java`: команды.

## Места, где вероятны ошибки компиляции (код писался без доступа к исходникам 26.3)
Это ожидаемо, чини по реальным сигнатурам 26.3:
- `BotConnection`: методы `send(...)`, `setReadOnly`, `handleDisconnection`, `setListenerForServerboundHandshake`, `setupInboundProtocol`. Там специально нет `@Override`. Если в 26.3 сигнатуры другие, подгони их так, чтобы пакеты отбрасывались. Поле `channel` в `net.minecraft.network.Connection` (имя в `@Accessor("channel")` должно совпадать с реальным).
- `BotPlayer.spawn`: конструктор `ServerPlayer(MinecraftServer, ServerLevel, GameProfile, ClientInformation)`, `CommonListenerCookie(profile, 0, clientInformation, false)`, `PlayerList.placeNewPlayer(Connection, ServerPlayer, CommonListenerCookie)`, `fixStartingPosition`, `snapTo`, `gameMode.changeGameModeForPlayer`, `DATA_PLAYER_MODE_CUSTOMISATION`.
- `BotPlayer`: `getInventory().setSelectedSlot`, `swing(InteractionHand, boolean)`, `blockInteractionRange()`, `gameMode.destroyBlock/useItemOn`, `foodData`, `die(DamageSource)`, `server.schedule(new TickTask(...))`, `connection.onDisconnect(DisconnectionDetails)`.
- `BotCommand`: `sendSuccess(Supplier<Component>, boolean)`, `BlockPosArgument`, `getRotation()`.
- `mixins.json`: `compatibilityLevel` можно поднять до `JAVA_25`, если Mixin это поддерживает.
Правило: сохраняй поведение, меняй только то, что нужно для компиляции и работоспособности.

## Критерий успеха
1. Сборка проходит без ошибок, jar создан.
2. (Если можешь запустить клиент/сервер с Fabric API) `/aibot spawn Bot1` создаёт бота, который сам начинает рубить деревья, крафтить верстак и кирку; `/aibot status Bot1` показывает текущую задачу и ресурсы; `/aibot brain Bot1 off` возвращает ручное управление (`/aibot forward` и т.д.). Если запуск невозможен, так и напиши, не утверждай, что проверил.

## Установка результата
jar положить в папку `mods` рядом с Fabric API 0.161.0+26.3 (Fabric Loader 0.19.5+, Java 25).
