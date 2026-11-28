package com.friendmod;

import com.friendmod.FriendEntity.Emote;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Мозг" для разговоров.
 *
 * КАК ДОБАВИТЬ СВОЮ ТЕМУ: найди список INTENTS ниже и допиши строчку по образцу:
 *   in("моя_тема", Emote.CHEER, "heart", 0, p("слово1", "слово2"), "Ответ 1", "Ответ 2"),
 * - слова пиши маленькими буквами, "ё" заменяй на "е";
 * - "=слово" значит "только целое слово" (иначе ищется кусочек: "дерев" найдёт "деревья");
 * - {name} в ответе заменится на имя игрока, {me} — на имя Друга;
 * - эмоции: NONE, WAVE, CHEER, DANCE, NOD, SHAKE, THINK, SAD;
 * - частицы: "heart" (сердечки), "happy" (зелёные искры), "note" (ноты), "angry" (злость) или "".
 * - число — сколько добавить к дружбе (может быть минусом).
 */
public class FriendChat {

    record Intent(String id, int emote, String particle, int friendship, String[] patterns, String[] answers) {}

    private static Intent in(String id, int emote, String particle, int friendship, String[] patterns, String... answers) {
        return new Intent(id, emote, particle, friendship, patterns, answers);
    }

    private static String[] p(String... s) {
        return s;
    }

    // ============================ ТЕМЫ ДЛЯ РАЗГОВОРА ============================
    private static final List<Intent> INTENTS = List.of(
            in("greet", Emote.WAVE, "", 0,
                    p("привет", "=приветик", "=прив", "здравству", "=хай", "=ку", "=хеллоу", "=хелло", "=hi", "=hello",
                            "=салют", "=здарова", "добрый день", "доброе утро", "добрый вечер", "=йо", "=алло"),
                    "Привет, {name}!", "О, привет! Рад тебя видеть!", "Здарова! Чем займёмся?",
                    "Приветик! Я как раз тебя ждал.", "Йо, {name}!"),
            in("howareyou", Emote.NONE, "", 0,
                    p("как дела", "как ты", "как жизнь", "как настроение", "как поживаешь", "что нового", "как сам", "как оно"),
                    "Отлично! А у тебя как?", "Лучше всех, ведь ты рядом! А ты как?",
                    "Нормально. Немного скучно — давай что-нибудь построим?",
                    "Хорошо! Только что считал облака. Они тут квадратные!"),
            in("fine", Emote.NOD, "", 0,
                    p("=хорошо", "=отлично", "=норм", "=нормально", "=супер", "=класс", "неплохо", "=прекрасно",
                            "все хорошо", "=пойдет", "=замечательно"),
                    "Вот и здорово!", "Рад слышать!", "Это главное!", "Супер! Тогда за приключениями?"),
            in("sad", Emote.NONE, "heart", 1,
                    p("грустно", "печаль", "мне плохо", "=плохо", "расстро", "=обидно", "тоскл", "одиноко", "все плохо"),
                    "Эй, не грусти. Я рядом!", "Хочешь, я потанцую, чтобы тебя развеселить? Напиши «потанцуй».",
                    "Всё наладится, честно. Пойдём построим что-нибудь классное?", "Я с тобой, {name}. Ты не один."),
            in("bored", Emote.THINK, "", 0,
                    p("скучно", "=скука", "нечего делать", "=скучаю"),
                    "Давай сыграем! Напиши «камень ножницы бумага», «угадай число» или «загадка».",
                    "Может, сходим в шахту за алмазами?", "Давай построим огромную башню!",
                    "Хочешь анекдот? Напиши «анекдот»."),
            in("tired", Emote.NONE, "", 0,
                    p("устал", "спать хочу", "хочу спать", "=сонный", "=сонная"),
                    "Отдохни! Ночью лучше спать в кровати — меньше монстров.",
                    "Я тоже немного устал. Посидим? Напиши «сядь».", "Береги себя, {name}."),
            in("whoareyou", Emote.WAVE, "", 0,
                    p("кто ты", "ты кто", "как тебя зовут", "твое имя", "представься", "=познакомимся"),
                    "Я {me}, твой друг и помощник!", "Меня зовут {me}. Я умею копать, рубить, охотиться и болтать!",
                    "Я {me}! Самый верный друг в этом кубическом мире."),
            in("age", Emote.THINK, "", 0,
                    p("сколько тебе лет", "твой возраст", "ты старый", "ты маленький"),
                    "Я появился, когда ты написал /friend. Так что я ещё совсем молодой!",
                    "В кубических годах мне примерно... три чанка. Шучу!"),
            in("wherefrom", Emote.THINK, "", 0,
                    p("откуда ты", "где ты живешь", "где живешь", "где твой дом"),
                    "Я из мира кубиков! Живу там же, где и ты.", "Мой дом — там, где ты, {name}."),
            in("alive", Emote.THINK, "", 0,
                    p("ты живой", "ты робот", "ты настоящий", "=бот", "ты ии", "нейросет", "ты программа", "ты человек"),
                    "Я друг из мода. Не совсем живой, но очень стараюсь!", "Я сделан из кода и дружбы.",
                    "Может, я и программа, но дружу по-настоящему!"),
            in("love", Emote.CHEER, "heart", 4,
                    p("люблю тебя", "ты мой друг", "лучший друг", "давай дружить", "будем друзьями", "обожаю тебя"),
                    "Ты тоже мой лучший друг!", "Конечно, мы друзья навсегда!", "Ура! Дружба — это сила!"),
            in("friendship", Emote.THINK, "", 0,
                    p("ты меня любишь", "как ты ко мне относишься", "мы дружим", "мы друзья", "я тебе нравлюсь",
                            "ты обижен", "ты обиделся", "ты на меня обижаешься")),
            in("compliment", Emote.CHEER, "heart", 3,
                    p("=молодец", "красав", "умниц", "=лучший", "ты крут", "=классный", "=крутой", "=круто", "ты умный",
                            "ты хороший", "=гений", "=мощно", "=респект", "=браво", "хорошая работа", "=топ"),
                    "Спасибо, стараюсь!", "Хе-хе, приятно!", "Мы отличная команда!", "Это всё благодаря тебе!"),
            in("insult", Emote.SAD, "angry", -5,
                    p("=дурак", "=тупой", "=глупый", "=идиот", "бесполезн", "=отстой", "ненавижу тебя", "ты плохой",
                            "=лох", "=нуб", "=урод", "=дебил", "=бесишь", "=заткнись", "=тупица"),
                    "Это было обидно...", "Эй, я же стараюсь...", "Я обиделся. Немножко.",
                    "Ну и ладно... *грустно ковыряет землю*"),
            in("sorry", Emote.NOD, "heart", 3,
                    p("прости", "извини", "=сорян", "=сори", "=сорри", "=виноват", "=виновата"),
                    "Ладно, я не обижаюсь!", "Всё хорошо, мир!", "Проехали! Друзья иногда ссорятся."),
            in("thanks", Emote.NOD, "heart", 1,
                    p("спасибо", "=спс", "=пасиб", "=пасибо", "благодар", "=сенкс", "=thanks", "=thx"),
                    "Всегда пожалуйста!", "Обращайся!", "Для тебя — что угодно!", "Не за что, {name}!"),
            in("bye", Emote.WAVE, "", 0,
                    p("=пока", "до свидан", "до встречи", "=бб", "я ухожу", "спокойной ночи", "=покеда", "до завтра", "=bye"),
                    "Пока! Буду ждать.", "До встречи, {name}!", "Возвращайся скорее!"),
            in("joke", Emote.CHEER, "happy", 1,
                    p("анекдот", "шутк", "пошути", "рассмеши", "смешное")),
            in("fact", Emote.THINK, "", 0,
                    p("=факт", "факт", "интересное", "расскажи что-нибудь", "расскажи что нибудь", "расскажи что то", "удиви")),
            in("favcolor", Emote.THINK, "", 0,
                    p("любимый цвет", "какой цвет"),
                    "Зелёный — как моя футболка и трава!", "Изумрудный! Как изумруды у жителей."),
            in("favfood", Emote.THINK, "", 0,
                    p("любимая еда", "что ты ешь", "что любишь есть", "ты голоден", "ты голодный", "хочешь есть", "ты кушаешь"),
                    "Обожаю печёную картошку!", "Торт! Но его сложно носить в кармане.",
                    "Золотые яблоки... но они дорогие, так что просто яблоки. Можешь угостить — ПКМ едой по мне!"),
            in("favmob", Emote.THINK, "", 0,
                    p("любимый моб", "любимое животное", "кто тебе нравится", "любимый зверь"),
                    "Волки! Они тоже верные друзья.", "Аксолотли — милые и помогают под водой.",
                    "Котики. Они пугают криперов!"),
            in("favblock", Emote.THINK, "", 0,
                    p("любимый блок", "любимый предмет"),
                    "Алмазный блок, конечно!", "Верстак. С него всё начинается."),
            in("fearq", Emote.SAD, "", 0,
                    p("чего боишься", "ты боишься", "тебе страшно"),
                    "Криперов! Подкрадываются и шипят...", "Вардена. Даже говорить о нём страшно.",
                    "Остаться одному. Поэтому я всегда рядом с тобой!"),
            in("scared", Emote.NOD, "", 0,
                    p("мне страшно", "=страшно", "=боюсь"),
                    "Не бойся, я тебя защищу!", "Я рядом, всё будет хорошо!", "Держись за мной!"),
            in("dream", Emote.THINK, "", 0,
                    p("мечта", "мечтаешь", "о чем думаешь", "что хочешь"),
                    "Мечтаю построить с тобой огромный замок!", "Хочу однажды победить дракона Края вместе с тобой.",
                    "Думаю о том, где спрятаны алмазы..."),
            in("whattodo", Emote.THINK, "", 0,
                    p("что делать", "чем заняться", "что посоветуешь", "есть идеи", "=идеи", "что будем делать", "что построить"),
                    "Давай построим дом! Я принесу дерево — напиши «добудь дерево».",
                    "Можно сходить в шахту за железом.", "Давай заведём ферму — я помогу собирать урожай!",
                    "Пойдём искать деревню жителей!"),
            in("time", Emote.THINK, "", 0,
                    p("сколько время", "который час", "сколько времени", "=время", "день или ночь")),
            in("weather", Emote.THINK, "", 0,
                    p("погод", "=дождь", "=гроза", "=снег")),
            in("laugh", Emote.CHEER, "happy", 0,
                    p("=ха", "=хаха", "=хахаха", "=ахах", "=ахаха", "=лол", "=ржу", "=хд", "=xd", "=смешно", "=ору", "=кек", "=lol"),
                    "Ха-ха!", "Хе-хе, рад, что тебе весело!", "Ахаха, я тоже!"),
            in("yes", Emote.NOD, "", 0,
                    p("=да", "=ага", "=угу", "=конечно", "=ок", "=окей", "=давай", "=ладно", "=согласен"),
                    "Отлично!", "Договорились!", "Вот и славно!"),
            in("no", Emote.NONE, "", 0,
                    p("=нет", "=неа", "не хочу", "=ненадо", "не надо"),
                    "Ну ладно.", "Как скажешь!", "Хорошо, не буду настаивать."),
            in("wow", Emote.CHEER, "", 0,
                    p("=вау", "=ого", "ничего себе", "=офигеть", "=обалдеть", "=жесть", "=wow"),
                    "Ага, сам в шоке!", "Вот это да!", "Круто же?"),
            in("family", Emote.THINK, "", 0,
                    p("семья", "родител", "=мама", "=папа", "сестр"),
                    "Моя семья — это ты!", "Я один такой... зато у меня есть ты!"),
            in("myname", Emote.THINK, "", 0,
                    p("как меня зовут", "ты помнишь меня", "=кто я", "знаешь меня", "мое имя")),
            in("stats", Emote.THINK, "", 0,
                    p("что ты сделал", "статистик", "сколько ты добыл", "твои успехи", "сколько ты убил")),
            in("sing", Emote.DANCE, "note", 1,
                    p("спой", "песн", "музык", "=пой"),
                    "Ля-ля-ля, я копаю и пою!", "Тук-тук кирочкой, бум-бум по камушку... Это моя песня!",
                    "Я пою как оцелот. То есть никак. Но с душой!"),
            in("hug", Emote.CHEER, "heart", 2,
                    p("обними", "обнимашк", "=обнять", "=обнимаю"),
                    "Обнимашки!", "*крепко обнимает*", "Ух, тёплые обнимашки!"),
            in("diamonds", Emote.THINK, "", 0,
                    p("алмаз"),
                    "Алмазы ищи глубоко, около уровня -59. Нужна железная кирка!",
                    "Совет: копай коридор на уровне -59 и смотри по сторонам."),
            in("monsters", Emote.NOD, "", 0,
                    p("монстр", "=зомби", "крипер", "скелет", "паук"),
                    "Не бойся, я тебя защищу!", "Если увижу — сразу в бой!",
                    "Криперов лучше ударить и отойти, пока не взорвались."),
            in("build", Emote.THINK, "", 0,
                    p("построим", "построить", "стройк", "=дом", "=домик", "=замок"),
                    "Давай! Я буду носить материалы. Скажи «добудь дерево» или «добудь камень».",
                    "Обожаю строить! Только чур окна побольше."),
            in("nether", Emote.THINK, "", 0,
                    p("=ад", "незер", "нижний мир", "=аду"),
                    "В Аду опасно! Надень хоть что-то золотое — пиглины это любят.",
                    "Для портала в Ад нужен обсидиан и зажигалка."),
            in("end", Emote.THINK, "", 0,
                    p("дракон", "=энд", "=край"),
                    "Чтобы попасть в Край, нужны глаза Эндера. Дракона победим вместе!"),
            in("gift", Emote.CHEER, "heart", 2,
                    p("подарок", "это тебе", "=держи"),
                    "Ого, спасибо! Чтобы угостить меня едой — нажми по мне ПКМ.", "Мне? Как приятно!"),
            in("here", Emote.WAVE, "", 0,
                    p("ты тут", "ты здесь", "=ау", "=эй"),
                    "Я тут, рядом!", "Здесь! Что такое?", "Слушаю тебя, {name}!"),
            in("back", Emote.WAVE, "", 0,
                    p("я вернулся", "я вернулась", "я пришел", "я пришла"),
                    "С возвращением!", "Ура, ты тут! Я скучал."),
            in("success", Emote.CHEER, "happy", 1,
                    p("я нашел", "я нашла", "я победил", "я сделал", "я построил", "я выиграл", "получилось"),
                    "Ура! Ты молодец, {name}!", "Вот это да! Горжусь тобой!", "Мы непобедимы!"),
            in("died", Emote.SAD, "", 0,
                    p("я умер", "меня убил", "я погиб", "я сдох", "я умерла"),
                    "Ох! Надеюсь, вещи не пропали...", "Эх... В следующий раз я буду рядом!"),
            in("look", Emote.NOD, "", 0,
                    p("=смотри", "гляди", "=глянь"),
                    "Ого! Классно!", "Вижу-вижу! Здорово!")
    );

    private static final String[] JOKES = {
            "Почему эндермены не играют в прятки? Стоит на них посмотреть — они сразу злятся!",
            "Почему крипер такой грустный? Его никто не обнимает — все сразу взрываются!",
            "Курица перешла дорогу. Знаешь зачем? Чтобы сбежать от меня, когда я пошёл за едой!",
            "Как называется корова, которая умеет крафтить? Мууу-стер на все руки!",
            "Мой любимый блок — песок. Всегда рядом. Особенно когда падает на голову.",
            "Зомби пришёл к доктору: «Доктор, я весь зелёный!» Доктор: «Ну так не стойте на солнце!»",
            "Почему скелет не пошёл на праздник? У него не было тела... то есть, для кого-то были только кости!",
            "Стив спрашивает жителя: «Сколько стоит?» Житель: «Хмм». Стив: «Дорого!»",
    };

    private static final String[] FACTS = {
            "Знаешь, что криперы появились из-за ошибки? Нотч хотел сделать свинью, но перепутал размеры.",
            "Эндермены не злятся, если смотреть на них в тыкве на голове!",
            "Если назвать овцу jeb_ биркой, она будет переливаться всеми цветами радуги!",
            "Если назвать моба Dinnerbone, он перевернётся вверх ногами!",
            "Кошки отпугивают криперов. Заведи котика — и дома будет спокойнее!",
            "Один день в Minecraft длится 20 минут реального времени.",
            "Звуки гаста записали из звуков кота композитора C418!",
            "Пчёлы опыляют посевы, и те растут быстрее.",
            "Алмазов больше всего глубоко внизу, около уровня -59.",
    };

    // {загадка, кусочек правильного ответа, как ответ пишется}
    private static final String[][] RIDDLES = {
            {"Зелёный, шипит и боится котов. Кто это?", "крипер", "крипер"},
            {"Высокий, чёрный, ворует блоки и злится, если на него смотреть. Кто?", "эндер", "эндермен"},
            {"Ночью без него темно. Делается из угля и палки. Что это?", "факел", "факел"},
            {"Летает в Аду, плачет и стреляет огнём. Кто это?", "гаст", "гаст"},
            {"Квадратный, деревянный, на нём крафтят всё подряд. Что это?", "верстак", "верстак"},
            {"На ней спят, а в Аду она взрывается. Что это?", "кроват", "кровать"},
            {"Мычит, даёт молоко и кожу. Кто?", "коров", "корова"},
    };

    private static final String[][] RECIPES = {
            {"верстак", "Верстак: 4 доски квадратом 2x2."},
            {"доск", "Доски: положи 1 бревно в сетку крафта — получишь 4 доски."},
            {"палк", "Палки: 2 доски друг над другом — получишь 4 палки."},
            {"факел", "Факел: уголь сверху, палка снизу — 4 факела."},
            {"кирк", "Кирка: 3 материала в верхний ряд и 2 палки по центру вниз."},
            {"топор", "Топор: 3 материала уголком сверху слева и 2 палки по центру."},
            {"меч", "Меч: 2 материала друг над другом и палка снизу."},
            {"лопат", "Лопата: 1 материал сверху и 2 палки под ним."},
            {"мотыг", "Мотыга: 2 материала сверху слева и 2 палки по центру."},
            {"печ", "Печь: 8 булыжников по кругу, центр пустой."},
            {"сундук", "Сундук: 8 досок по кругу, центр пустой."},
            {"кроват", "Кровать: 3 шерсти одного цвета сверху и 3 доски под ними."},
            {"лодк", "Лодка: 5 досок буквой U."},
            {"двер", "Дверь: 6 досок в два столбика."},
            {"лестниц", "Лестница: 7 палок буквой H."},
            {"ведр", "Ведро: 3 железных слитка буквой V."},
            {"щит", "Щит: 6 досок буквой Y и железный слиток сверху по центру."},
            {"стрел", "Стрелы: кремень, палка и перо — сверху вниз."},
            {"лук", "Лук: 3 палки дугой и 3 нити с другой стороны."},
            {"удочк", "Удочка: 3 палки по диагонали и 2 нити вниз."},
            {"компас", "Компас: 4 железных слитка крестом и редстоун в центре."},
            {"хлеб", "Хлеб: 3 пшеницы в ряд."},
            {"торт", "Торт: 3 ведра молока сверху, сахар-яйцо-сахар в центре, 3 пшеницы снизу."},
            {"зажигалк", "Зажигалка: железный слиток и кремень."},
            {"портал", "Портал в Ад: рамка из обсидиана 4 на 5 (углы не обязательны), подожги зажигалкой."},
            {"наковальн", "Наковальня: 3 железных блока сверху, 1 слиток в центре, 3 слитка снизу."},
            {"чарован", "Стол зачарований: книга сверху, 2 алмаза по бокам, 4 обсидиана снизу."},
            {"фонар", "Фонарь: факел в центре и 8 железных самородков вокруг."},
            {"ножниц", "Ножницы: 2 железных слитка по диагонали."},
            {"брон", "Броня: шлем — 5 материалов буквой П, нагрудник — 8, поножи — 7, ботинки — 4."},
            {"шлем", "Шлем: 5 материалов буквой П."},
            {"нагрудник", "Нагрудник: 8 материалов, пусто только в центре сверху."},
    };

    private static final String[] THOUGHTS = {
            "Интересно, а у куриц есть друзья?", "Я тут подумал... а давай построим башню до облаков?",
            "Красиво тут.", "Если что — я рядом!", "Мне нравится с тобой гулять.",
            "Кажется, я слышал шипение... Шучу!", "Хочешь анекдот? Напиши «анекдот».",
            "Давай поиграем? Напиши «угадай число» или «загадка».", "Эх, сейчас бы печёной картошки...",
            "А ты знал, что я умею танцевать? Напиши «потанцуй»!", "Интересно, сколько алмазов под нами...",
            "Хорошо, что мы друзья.",
    };

    // ============================ СОСТОЯНИЕ ============================
    private final FriendEntity f;
    private boolean rpsActive, awaitingName, askedName;
    private int guessNumber, guessTries;
    private int riddleIndex = -1;
    private int jokeIndex, factIndex;
    private String lastTopic = "";

    public FriendChat(FriendEntity friend) {
        this.f = friend;
    }

    // ============================ ГЛАВНЫЙ РАЗБОР ============================

    public void onMessage(String raw, PlayerEntity player) {
        String m = normalize(raw);
        Set<String> words = words(m);
        boolean called = m.contains(normalize(f.getName().getString()));
        boolean near = f.squaredDistanceTo(player) < 24 * 24;

        if (handleActiveGame(m, words, raw, player)) return;
        if (handleMemory(m, raw, player)) return;
        if (handleGameStart(m, words)) return;
        if (handleCraft(m)) return;
        if (handleActions(m, words, player)) return;
        if (handleAndYou(m)) return;

        Intent intent = findIntent(m, words);
        if (intent != null) {
            respond(intent, player);
            return;
        }

        if (isQuestion(m, words)) {
            answerQuestion(m, words);
            return;
        }

        if (called || near) {
            f.emote(Emote.THINK, 40);
            f.reply(f.pick("Хм, интересно... Расскажи ещё!", "Ого. А что было дальше?", "Понимаю.",
                    "Не всё понял, но звучит здорово!", "Я пока учусь понимать людей. Напиши «что умеешь».",
                    "Ага-ага.", "Правда? Круто!"), true);
        }
    }

    // ---------- Мини-игры, которые уже идут ----------
    private boolean handleActiveGame(String m, Set<String> words, String raw, PlayerEntity player) {
        if (rpsActive) {
            rpsActive = false;
            int choice = m.contains("камен") || m.contains("камн") ? 0 : m.contains("ножниц") ? 1 : m.contains("бумаг") ? 2 : -1;
            if (choice >= 0) {
                String[] names = {"камень", "ножницы", "бумага"};
                int mine = f.getRandom().nextInt(3);
                int result = (mine - choice + 3) % 3; // 1 — ты выиграл, 2 — я выиграл
                String text = "У меня " + names[mine] + "! ";
                if (result == 0) {
                    f.emote(Emote.THINK, 40);
                    text += "Ничья! Ещё раз? Напиши «кнб».";
                } else if (result == 1) {
                    f.emote(Emote.SAD, 40);
                    text += "Ты выиграл! Эх... Реванш? Напиши «кнб».";
                } else {
                    f.emote(Emote.CHEER, 40);
                    f.particles(ParticleTypes.HAPPY_VILLAGER, 4);
                    text += "Я выиграл! Ура! Ещё раз? Напиши «кнб».";
                }
                f.reply(text, true);
                return true;
            }
        }
        if (guessNumber > 0) {
            Matcher num = Pattern.compile("\\d+").matcher(m);
            if (!num.find()) {
                guessNumber = 0; // передумал играть
                return false;
            }
            int guess = Integer.parseInt(num.group());
            guessTries--;
            if (guess == guessNumber) {
                guessNumber = 0;
                f.emote(Emote.CHEER, 50);
                f.particles(ParticleTypes.HEART, 3);
                f.changeFriendship(1);
                f.reply("Угадал! Это было " + guess + "! Ты экстрасенс!", true);
            } else if (guessTries <= 0) {
                f.emote(Emote.SHAKE, 40);
                f.reply("Не угадал! Я загадал " + guessNumber + ". Сыграем ещё? Напиши «угадай число».", true);
                guessNumber = 0;
            } else {
                f.emote(Emote.SHAKE, 30);
                f.reply("Нет! Моё число " + (guess < guessNumber ? "больше" : "меньше") + ". Осталось попыток: " + guessTries + ".", true);
            }
            return true;
        }
        if (riddleIndex >= 0) {
            int idx = riddleIndex;
            riddleIndex = -1;
            if (words.size() > 5) return false; // похоже, уже про другое
            if (m.contains(RIDDLES[idx][1])) {
                f.emote(Emote.CHEER, 50);
                f.particles(ParticleTypes.HAPPY_VILLAGER, 5);
                f.reply(f.pick("Правильно! Ты умный!", "Верно! Загадать ещё? Напиши «загадка».", "Точно! Браво!"), true);
            } else {
                f.emote(Emote.SHAKE, 40);
                f.reply("Неа! Правильный ответ: " + RIDDLES[idx][2] + ". Ещё загадку? Напиши «загадка».", true);
            }
            return true;
        }
        if (awaitingName) {
            awaitingName = false;
            if (words.size() <= 2 && !hasActionVerb(m)) {
                String name = cleanName(raw);
                if (!name.isEmpty()) {
                    f.ownerNick = name;
                    f.emote(Emote.CHEER, 40);
                    f.particles(ParticleTypes.HEART, 3);
                    f.reply("Приятно познакомиться, " + name + "! Запомнил.", true);
                    return true;
                }
            }
        }
        return false;
    }

    // ---------- Память: имена и то, что ты любишь ----------
    private boolean handleMemory(String m, String raw, PlayerEntity player) {
        for (String key : new String[]{"меня зовут ", "зови меня ", "мое имя "}) {
            if (m.contains(key) && !m.contains("как меня зовут")) {
                String name = cleanName(after(raw, m, key));
                if (!name.isEmpty()) {
                    f.ownerNick = name;
                    f.emote(Emote.CHEER, 40);
                    f.particles(ParticleTypes.HEART, 3);
                    f.changeFriendship(2);
                    f.reply("Приятно познакомиться, " + name + "! Запомнил.", true);
                    return true;
                }
            }
        }
        for (String key : new String[]{"тебя зовут ", "назову тебя ", "будешь "}) {
            if (m.contains(key) && !m.contains("как тебя зовут") && (!key.equals("будешь ") || m.contains("будешь зваться"))) {
                String k = key.equals("будешь ") ? "будешь зваться " : key;
                String name = cleanName(after(raw, m, k));
                if (!name.isEmpty()) {
                    f.setCustomName(net.minecraft.text.Text.literal(name));
                    f.emote(Emote.CHEER, 40);
                    f.reply("Отлично! Теперь меня зовут " + name + "!", true);
                    return true;
                }
            }
        }
        if (m.contains("что я люблю") || m.contains("помнишь что я люблю")) {
            if (f.likes.isEmpty()) f.reply("Ты мне ещё не рассказывал. Напиши «я люблю ...»!", true);
            else f.reply("Ты любишь: " + String.join(", ", f.likes) + ". Я всё помню!", true);
            f.emote(Emote.THINK, 40);
            return true;
        }
        String likeKey = m.contains("я люблю ") ? "я люблю " : m.contains("мне нравится ") ? "мне нравится " : null;
        if (likeKey != null) {
            String thing = after(raw, m, likeKey).replaceAll("[^\\p{L}\\p{N} -]", "").trim();
            if (thing.length() > 30) thing = thing.substring(0, 30);
            String lower = normalize(thing);
            if (!thing.isEmpty() && !lower.startsWith("тебя") && !lower.startsWith("тебе")) {
                f.likes.remove(thing);
                f.likes.add(thing);
                while (f.likes.size() > 8) f.likes.remove(0);
                f.emote(Emote.NOD, 40);
                f.particles(ParticleTypes.HEART, 2);
                f.reply(f.pick("Запомнил: ты любишь " + thing + "!", "Классно! Буду знать, что ты любишь " + thing + ".",
                        "Я тоже люблю " + thing + "! Ну, наверное :)"), true);
                return true;
            }
        }
        return false;
    }

    // ---------- Начать мини-игру ----------
    private boolean handleGameStart(String m, Set<String> words) {
        if ((m.contains("ножниц") && (m.contains("бумаг") || m.contains("камен"))) || words.contains("кнб")
                || m.contains("цу-е-фа") || m.contains("цуефа")) {
            rpsActive = true;
            f.emote(Emote.CHEER, 30);
            f.reply("Давай! Камень, ножницы или бумага? Пиши!", true);
            return true;
        }
        if (m.contains("угадай число") || m.contains("загадай число") || m.contains("угадайк")) {
            guessNumber = 1 + f.getRandom().nextInt(10);
            guessTries = 3;
            f.emote(Emote.THINK, 40);
            f.reply("Я загадал число от 1 до 10. У тебя 3 попытки! Пиши число.", true);
            return true;
        }
        if (m.contains("загадк") || m.contains("загадай")) {
            riddleIndex = f.getRandom().nextInt(RIDDLES.length);
            f.emote(Emote.THINK, 40);
            f.reply("Загадка: " + RIDDLES[riddleIndex][0], true);
            return true;
        }
        if (m.contains("сыграем") || m.contains("поиграем") || m.contains("давай играть") || m.contains("во что поиграть")
                || words.contains("игру") || words.contains("поиграть")) {
            f.emote(Emote.CHEER, 30);
            f.reply("Давай! Я знаю игры: «камень ножницы бумага», «угадай число» и «загадка». Выбирай!", true);
            return true;
        }
        return false;
    }

    // ---------- Рецепты крафта ----------
    private boolean handleCraft(String m) {
        boolean asksCraft = m.contains("крафт") || m.contains("рецепт")
                || (m.contains("как") && (m.contains("сделать") || m.contains("создать") || m.contains("смастерить")));
        if (!asksCraft) return false;
        for (String[] r : RECIPES) {
            if (m.contains(r[0])) {
                f.emote(Emote.THINK, 40);
                f.reply(r[1], true);
                return true;
            }
        }
        if (m.contains("крафт") || m.contains("рецепт")) {
            f.emote(Emote.SHAKE, 30);
            f.reply("Этот рецепт я не знаю. Спроси про верстак, факел, кирку, печь, кровать, портал...", true);
            return true;
        }
        return false;
    }

    // ---------- Просьбы и команды ----------
    private boolean handleActions(String m, Set<String> words, PlayerEntity player) {
        // Эмоции
        if (hasAny(words, "сядь", "садись", "присядь", "сесть", "посиди", "присаживайся")) {
            if (f.getEmote() == Emote.SIT) f.reply("Я и так сижу!", true);
            else f.handleCommand("sit", player, true);
            return true;
        }
        if (hasAny(words, "встань", "вставай", "подъем", "поднимайся", "проснись", "просыпайся", "встать")) {
            f.handleCommand("stand", player, true);
            return true;
        }
        if (hasAny(words, "спи", "поспи", "ложись", "засыпай", "вздремни", "усни")
                || (words.contains("спать") && (m.contains("иди") || m.contains("пора") || m.contains("ложись")))) {
            f.handleCommand("sleep", player, true);
            return true;
        }
        if (m.contains("танц") || m.contains("станцуй") || m.contains("потанцуй")) {
            f.handleCommand("dance", player, true);
            return true;
        }
        if (m.contains("помаши") || m.contains("поздоровайся")) {
            f.handleCommand("wave", player, true);
            return true;
        }
        if (hasAny(words, "прыгни", "попрыгай", "прыгай")) {
            f.handleCommand("jump", player, true);
            return true;
        }

        // Работа (нужен глагол-просьба, чтобы "любишь дерево?" не отправляло рубить)
        boolean act = hasActionVerb(m) || words.size() == 1;
        if (act && (m.contains("дерев") || m.contains("древес") || m.contains("бревн") || m.contains("доск"))) {
            f.handleCommand("wood", player, true); return true;
        }
        if (act && (m.contains("уголь") || m.contains("угл"))) { f.handleCommand("coal", player, true); return true; }
        if (act && m.contains("желез")) { f.handleCommand("iron", player, true); return true; }
        if (act && (m.contains("камен") || m.contains("камн") || m.contains("булыжн"))) {
            f.handleCommand("stone", player, true); return true;
        }
        if (act && (m.contains("урожа") || m.contains("пшениц") || m.contains("морков") || m.contains("картош")
                || m.contains("свекл") || m.contains("ферм"))) {
            f.handleCommand("harvest", player, true); return true;
        }
        if (m.contains("охот") || (act && (hasAny(words, "еды", "еду", "еда", "поесть", "покушать", "мяса", "мясо", "пищи")))
                || (m.contains("хочу") && words.contains("есть")) || (words.contains("я") && m.contains("голод"))) {
            f.handleCommand("food", player, true); return true;
        }
        if (m.contains("телепорт") || words.contains("тп")) { f.handleCommand("tp", player, true); return true; }
        if (hasAny(words, "стой", "стоп", "жди", "подожди", "замри", "стоять") || m.contains("останов")) {
            f.handleCommand("stay", player, true); return true;
        }
        if (m.contains("отдай") || m.contains("верни") || m.contains("дай вещи") || m.contains("что у тебя")
                || (words.contains("принеси") && words.size() <= 2)) {
            f.handleCommand("give", player, true); return true;
        }
        if (m.contains("за мной") || m.contains("ко мне") || hasAny(words, "сюда", "пошли", "пойдем", "идем", "иди", "следуй", "пошли")) {
            f.handleCommand("follow", player, true); return true;
        }
        if (m.contains("что делаешь") || m.contains("чем занят") || m.contains("что ты делаешь")) {
            f.handleCommand("status", player, true); return true;
        }
        if (m.contains("что умеешь") || m.contains("что ты умеешь") || m.contains("помощь") || m.contains("команды") || m.contains("что ты можешь")
                || hasAny(words, "help", "помоги")) {
            f.emote(Emote.THINK, 60);
            f.reply("Я умею: рубить дерево, копать камень/уголь/железо, добывать еду, собирать урожай, ходить за тобой, "
                    + "ждать, сидеть, спать, танцевать. Могу болтать, шутить, рассказывать факты и рецепты крафта, "
                    + "играть в «кнб», «угадай число» и «загадка». Запоминаю твоё имя и что ты любишь. "
                    + "Нажми R рядом со мной для меню, а ПКМ едой — чтобы угостить!", true);
            return true;
        }
        return false;
    }

    // ---------- "А ты?" ----------
    private boolean handleAndYou(String m) {
        String t = m.replaceAll("[^\\p{L} ]", " ").replaceAll(" +", " ").trim();
        boolean ends = t.endsWith(" а ты") || t.endsWith(" а у тебя") || t.endsWith(" а ты как") || t.endsWith(" а сам")
                || t.endsWith(" у тебя как");
        if (ends || t.equals("а ты") || t.equals("а у тебя") || t.equals("а ты как") || t.equals("у тебя как") || t.equals("а сам")) {
            f.emote(Emote.CHEER, 30);
            String prefix = "";
            if (ends) {
                if (t.contains("плохо") || t.contains("грустно") || t.contains("так себе")) prefix = "Не грусти, я рядом! ";
                else prefix = "Рад слышать! ";
            }
            if (ends || lastTopic.equals("howareyou") || lastTopic.equals("fine") || lastTopic.equals("sad")) {
                lastTopic = "andyou";
                f.reply(prefix + f.pick("У меня всё супер! Особенно когда ты рядом.", "Я в порядке! Готов к приключениям."), true);
            } else {
                f.reply(f.pick("А я просто рад быть рядом с тобой!", "Я? Я лучший друг на свете, вот я кто!"), true);
            }
            return true;
        }
        return false;
    }

    // ---------- Ответ на тему ----------
    private void respond(Intent in, PlayerEntity player) {
        if (in.emote() != Emote.NONE) f.emote(in.emote(), in.emote() == Emote.DANCE ? 80 : 50);
        switch (in.particle()) {
            case "heart" -> f.particles(ParticleTypes.HEART, 3);
            case "happy" -> f.particles(ParticleTypes.HAPPY_VILLAGER, 5);
            case "note" -> f.particles(ParticleTypes.NOTE, 4);
            case "angry" -> f.particles(ParticleTypes.ANGRY_VILLAGER, 3);
            default -> { }
        }
        if (in.friendship() != 0) f.changeFriendship(in.friendship());

        String text = switch (in.id()) {
            case "joke" -> JOKES[jokeIndex++ % JOKES.length];
            case "fact" -> FACTS[factIndex++ % FACTS.length];
            case "time" -> timeText();
            case "weather" -> weatherText();
            case "friendship" -> friendshipText();
            case "stats" -> "Я добыл блоков: " + f.statBlocks + ", победил монстров: " + f.statMonsters
                    + ", поймал животных: " + f.statAnimals + ", собрал урожая: " + f.statCrops
                    + ", принёс тебе вещи " + f.statDeliveries + " раз!";
            case "myname" -> f.ownerNick.isEmpty()
                    ? "Ты мне ещё не сказал! Напиши «меня зовут ...»."
                    : "Конечно помню! Тебя зовут " + f.ownerNick + ".";
            default -> f.pick(in.answers());
        };
        lastTopic = in.id();
        f.reply(fill(text, player), true);
    }

    private String timeText() {
        long t = f.getWorld().getTimeOfDay() % 24000L;
        int hours = (int) ((t / 1000 + 6) % 24);
        int minutes = (int) (t % 1000 * 60 / 1000);
        String part = (t < 12500) ? "Сейчас день." : "Сейчас ночь — осторожнее!";
        return String.format("По игровым часам примерно %02d:%02d. %s", hours, minutes, part);
    }

    private String weatherText() {
        World w = f.getWorld();
        if (w.getRegistryKey() == World.NETHER) return "Тут, в Аду, погоды нет. Только жара и лава!";
        if (w.getRegistryKey() == World.END) return "В Краю нет погоды. Только темнота и эндермены...";
        if (w.isThundering()) return "Гроза! Осторожно — молния может зарядить крипера.";
        if (w.isRaining()) return "Идёт дождь. Хорошо, что я не эндермен — они воду не любят!";
        return "Ясно! Отличная погода для приключений.";
    }

    private String friendshipText() {
        int fr = f.friendship;
        String s;
        if (fr >= 85) s = "Ты мой самый лучший друг на свете!";
        else if (fr >= 60) s = "Мы отличные друзья!";
        else if (fr >= 35) s = "Мы друзья, но иногда ты меня обижаешь.";
        else s = "Честно? Я немного обижен... Но всё можно исправить!";
        return s + " (дружба: " + fr + "/100)";
    }

    // ---------- Вопросы, которых нет в списке ----------
    private boolean isQuestion(String m, Set<String> words) {
        return m.trim().endsWith("?") || m.startsWith("ты ") || m.startsWith("а ты ")
                || hasAny(words, "можешь", "будешь", "хочешь", "любишь", "умеешь", "знаешь");
    }

    private void answerQuestion(String m, Set<String> words) {
        if (hasAny(words, "почему", "зачем", "как", "где", "когда", "что", "кто", "сколько", "какой", "какая", "куда")) {
            f.emote(Emote.THINK, 50);
            f.reply(f.pick("Хороший вопрос! Даже не знаю...", "Хм, надо подумать...", "Я ещё учусь, не всё знаю.",
                    "Спроси что-нибудь попроще, например «расскажи факт»!"), true);
            return;
        }
        int r = f.getRandom().nextInt(3);
        if (r == 0) {
            f.emote(Emote.NOD, 40);
            f.reply(f.pick("Да!", "Конечно!", "Ещё бы!", "Думаю, да."), true);
        } else if (r == 1) {
            f.emote(Emote.SHAKE, 40);
            f.reply(f.pick("Нет.", "Не-а.", "Вряд ли.", "Не думаю."), true);
        } else {
            f.emote(Emote.THINK, 40);
            f.reply(f.pick("Хм... может быть.", "Сложный вопрос!", "Спроси попозже, я подумаю."), true);
        }
    }

    // ============================ САМ ЗАВОДИТ РАЗГОВОР ============================

    public void idleChatter(PlayerEntity owner) {
        World w = f.getWorld();
        int r = f.getRandom().nextInt(10);

        if (f.ownerNick.isEmpty() && !askedName) {
            askedName = true;
            awaitingName = true;
            f.emote(Emote.THINK, 40);
            f.say("Кстати, а как тебя зовут? Напиши своё имя.");
            return;
        }
        if (owner.getHealth() < 8) {
            f.emote(Emote.SAD, 40);
            f.say("Ты ранен! Поешь и отдохни, а я покараулю.");
        } else if (owner.getHungerManager().getFoodLevel() < 8) {
            f.say("Слышу, у тебя живот урчит. Сказать мне «добудь еды»?");
        } else if (w.isThundering()) {
            f.say("Ух, какая гроза! Давай спрячемся.");
        } else if (w.isRaining() && r < 4) {
            f.say(f.pick("Опять дождь... Хорошо, что я не эндермен.", "Люблю звук дождя по блокам."));
        } else if (w.isNight() && r < 4) {
            f.say(f.pick("Ночь... Слышишь, как стонут зомби?", "Может, поспим? Ночью лучше спать.", "Звёзды тут квадратные. Красиво!"));
        } else if (!f.likes.isEmpty() && r < 2) {
            f.emote(Emote.NOD, 40);
            f.say("Помню, ты любишь " + f.likes.get(f.getRandom().nextInt(f.likes.size())) + ". Это круто!");
        } else if (r < 3 && f.friendship >= 70) {
            f.emote(Emote.CHEER, 40);
            f.particles(ParticleTypes.HEART, 2);
            f.say(f.pick("Ты знаешь, ты мой лучший друг!", "Хорошо, что ты у меня есть, " + f.ownerName(owner) + "!"));
        } else {
            f.emote(f.pick(Emote.THINK, Emote.NOD, Emote.WAVE, Emote.DANCE), 50);
            f.say(f.pick(THOUGHTS));
        }
    }

    // ============================ ПОМОЩНИКИ ============================

    private Intent findIntent(String m, Set<String> words) {
        Intent best = null;
        int bestScore = 0;
        for (Intent in : INTENTS) {
            int score = 0;
            for (String pat : in.patterns()) {
                if (pat.startsWith("=")) {
                    if (words.contains(pat.substring(1))) score += pat.length() - 1;
                } else if (m.contains(pat)) {
                    score += pat.length();
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = in;
            }
        }
        return best;
    }

    private static final String[] ACTION_VERBS = {
            "добуд", "добы", "принес", "неси", "найд", "найти", "копа", "руб", "достан", "достать", "собер",
            "собрать", "набер", "набрать", "нарой", "поищ", "ищи", "майн", "сходи", "сгоняй", "хочу", "нужн",
            "надо", "давай", "можешь", "иди за", "дай ", "добывай"
    };

    private static boolean hasActionVerb(String m) {
        String padded = m + " ";
        for (String v : ACTION_VERBS) if (padded.contains(v)) return true;
        return false;
    }

    private static boolean hasAny(Set<String> words, String... options) {
        for (String o : options) if (words.contains(o)) return true;
        return false;
    }

    static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    private static Set<String> words(String m) {
        return new HashSet<>(Arrays.asList(m.split("[^\\p{L}\\p{N}]+")));
    }

    /** Текст после ключевых слов, из оригинального сообщения (с большими буквами). */
    private static String after(String raw, String m, String key) {
        int idx = m.indexOf(key);
        if (idx < 0 || idx + key.length() > raw.length()) return "";
        String rest = raw.substring(idx + key.length());
        String[] parts = rest.split("[,.!?;]");
        return parts.length > 0 ? parts[0] : "";
    }

    private static String cleanName(String s) {
        String name = s.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        if (name.length() > 16) name = name.substring(0, 16).trim();
        if (name.isEmpty()) return "";
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private String fill(String text, PlayerEntity player) {
        return text.replace("{name}", f.ownerName(player)).replace("{me}", f.getName().getString());
    }
}
