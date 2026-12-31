-- game/academy.lua — the Node Academy curriculum.
--
-- Pure data plus small accessors. The node diagram in main.lua reads the
-- current exercise through these functions (they are the "call → text" and
-- "call → number" nodes), so the game logic stays visible as nodes while the
-- content stays plain Lua. Add a lesson here and it appears in the game.
local academy = {}

-- Each exercise: q = question, options = answers, answer = index of the right
-- one, tip = the explanation shown after answering.
local function lesson(title, exercises)
    return { title = title, exercises = exercises }
end

local function e(q, a, b, c, answer, tip)
    return { q = q, options = { a, b, c }, answer = answer, tip = tip }
end

academy.units = {
    { title = "Meet the nodes", lessons = {
        lesson("Events start everything", {
            e("Where does every node diagram begin?",
                "With an event node", "With a print node", "With a variable", 1,
                "Events are the left-most nodes: love.load, love.update, love.draw. LÖVE calls them for you."),
            e("Which event runs once when the game starts?",
                "love.load", "love.draw", "love.keypressed", 1,
                "love.load runs a single time. Use it to set starting values."),
            e("Which event runs about 60 times per second to draw?",
                "love.update", "love.draw", "love.mousepressed", 2,
                "love.draw redraws the screen every frame. Drawing nodes belong after it."),
            e("What does love.update receive every frame?",
                "The key that was pressed", "dt, the time since the last frame", "The mouse position", 2,
                "dt (delta time) is a value node inside love.update. Multiply by it to move at the same speed on every phone."),
        }),
        lesson("Actions do the work", {
            e("How do you connect an event to an action?",
                "Drag from the event's arrow to the action's arrow", "Double-tap both nodes", "Name them the same", 1,
                "Execution flows left to right along the white arrows: event, then action, then action."),
            e("Which node puts text on the screen?",
                "print", "love.graphics.print", "love.graphics.rectangle", 2,
                "print writes to the console; love.graphics.print draws text at an x and y."),
            e("An action with no arrow coming into it will...",
                "Run every frame", "Never run", "Run once at the start", 2,
                "Actions only run when something executes them. The preview warns about unconnected actions."),
            e("How many actions can follow one event?",
                "One", "Two", "As many as you chain", 3,
                "Chain them: love.draw, then set color, then rectangle, then text."),
        }),
        lesson("Your first diagram", {
            e("What is the white triangle on the right side of a node?",
                "A decoration", "Its execution output: where the flow continues", "A delete button", 2,
                "Drag from that triangle to the next action to connect them."),
            e("How do you change the text a print node shows?",
                "Tap the value on the node twice", "Rename the file", "Zoom in", 1,
                "Tap the node once to select it, tap its value again to edit, or use the parameters button."),
            e("Which button writes your diagram into the Lua file?",
                "SAVE", "PREVIEW", "ORGANIZE", 1,
                "SAVE generates the Lua and stores the diagram. PREVIEW shows the code first."),
            e("Long-pressing an empty spot of the canvas...",
                "Deletes everything", "Opens the node catalog right there", "Zooms out", 2,
                "Long-press or double-tap empty canvas to add a node where your finger was."),
        }),
    } },
    { title = "Values and variables", lessons = {
        lesson("Numbers and text", {
            e("Which node is a plain number like 10?",
                "number", "text", "random", 1,
                "Value nodes hold data. Connect a number node to any round input."),
            e("What are the round sockets on a node?",
                "Execution outputs", "Data inputs: values the node needs", "Anchors for dragging", 2,
                "Round sockets take values. White triangles carry execution; round sockets carry data."),
            e("The math node add needs...",
                "Two numbers, A and B", "One event", "A key", 1,
                "A and B can be typed numbers or values connected from other nodes."),
            e("Which node turns 42 into \"42\"?",
                "to number", "to text", "length", 2,
                "to text (tostring) converts a number so it can be joined to other text."),
        }),
        lesson("Variables remember", {
            e("What is a variable?",
                "A kind of event", "A named box that keeps a value between frames", "A drawing command", 2,
                "Variables keep score, lives, position... anything the game must remember."),
            e("Which node changes a variable?",
                "set number", "love.draw", "if", 1,
                "set number writes a value; increase variable adds to it; get number reads it."),
            e("Where do you give a variable its starting value?",
                "In love.load", "In love.draw", "In the file name", 1,
                "love.load runs once, so it is the place to set score = 0, lives = 3, and so on."),
            e("Reading a number variable that was never set gives...",
                "An error", "0", "The last value", 2,
                "Number variables fall back to 0 and text variables to an empty text, so the diagram keeps running."),
        }),
        lesson("Joining text", {
            e("Which node combines \"Score: \" and 10 into one text?",
                "add", "join", "if", 2,
                "join (..) puts two texts together. Convert the number first with to text."),
            e("What does join need on both sides?",
                "Events", "Texts (numbers are converted with to text)", "Booleans only", 2,
                "Anything can be joined after converting it to text."),
            e("Which node counts the characters of a text?",
                "length", "random", "floor", 1,
                "length (#) tells you how long a text is."),
            e("What is the result of join(\"Hi \", \"there\")?",
                "Hithere", "Hi there", "there Hi", 2,
                "The space is kept because it is part of the first text."),
        }),
    } },
    { title = "Making decisions", lessons = {
        lesson("Comparisons", {
            e("Which node answers a yes/no question such as score > 10?",
                "greater", "print", "set number", 1,
                "Comparison nodes produce true or false: >, <, >=, <=, ==, ~=."),
            e("What does the == node check?",
                "If two values are equal", "If a value is bigger", "If a file exists", 1,
                "== means equal, ~= means not equal."),
            e("What does a comparison produce?",
                "A number", "A true or false value", "A sound", 2,
                "Booleans feed the condition input of an if node."),
            e("score = 7. Is score >= 10 true or false?",
                "True", "False", "It depends on the frame", 2,
                "7 is not 10 or more, so the answer is false."),
        }),
        lesson("If and else", {
            e("What does the if node do with its condition?",
                "Runs its body only when the condition is true", "Always runs the body", "Deletes the body", 1,
                "The top output (then) runs when true; the arrow that leaves the if continues either way."),
            e("What is extra about the if/else node?",
                "It loops", "It has a second body for when the condition is false", "It draws faster", 2,
                "if/else has three outputs: after, then, else."),
            e("Where do you connect the condition?",
                "To the round input on the left of the if node", "To the event", "To the else output", 1,
                "Connect a comparison or a boolean variable to the condition socket."),
            e("lives = 0. Which node sends the game to the game-over screen?",
                "if lives <= 0", "set color", "for", 1,
                "Inside the if: set screen = \"over\"."),
        }),
        lesson("Logic: and, or, not", {
            e("Which node is true only when BOTH inputs are true?",
                "or", "and", "not", 2,
                "and is used for hit testing: x is inside AND y is inside."),
            e("What does the not node do?",
                "Flips true and false", "Adds numbers", "Repeats an action", 1,
                "not true is false; not false is true."),
            e("x = 15, inside = x > 10 and x < 20. Inside is...",
                "True", "False", "15", 1,
                "Both comparisons are true, so the and node is true."),
            e("Which node is true when AT LEAST ONE input is true?",
                "and", "or", "not", 2,
                "or is handy for keys: key == \"left\" or key == \"a\"."),
        }),
    } },
    { title = "Repeating and lists", lessons = {
        lesson("For loops", {
            e("What does the for node do?",
                "Runs its body a number of times", "Draws once", "Ends the game", 1,
                "Give it a count and everything inside its body repeats."),
            e("How do you put an action inside a loop?",
                "Connect it to the loop's body output", "Name it loop", "Connect it to love.load", 1,
                "The body output is the second white triangle on the for node."),
            e("for count = 5. How many times does the body run?",
                "4", "5", "6", 2,
                "The body runs once per step: 1, 2, 3, 4, 5."),
            e("Where does the flow continue after the loop finishes?",
                "On the loop's first output (after)", "It never continues", "Back at love.load", 1,
                "The after output runs once, after all the steps."),
        }),
        lesson("The loop index", {
            e("Which node gives the current step number inside a loop?",
                "index", "random", "time", 1,
                "index is 1 on the first step, 2 on the second, and so on."),
            e("Why draw ten boxes with index * 40?",
                "It colours them", "It spaces them 40 pixels apart", "It makes them smaller", 2,
                "Multiply the index to spread the drawings across the screen."),
            e("Can the index be used outside the loop?",
                "Yes, anywhere", "No, only inside the loop body", "Only in love.load", 2,
                "The editor shows an error if you connect index to something after the loop."),
            e("for count = length of a list. What is this good for?",
                "Doing something for every item in the list", "Making the game faster", "Saving the file", 1,
                "Connect list length to the count to visit every item."),
        }),
        lesson("Lists and random", {
            e("Which node creates a list?",
                "create list", "if", "love.draw", 1,
                "Give it a name, then append items to it."),
            e("How do you read the third item of a list?",
                "get item with index 3", "set item with index 3", "join", 1,
                "Lists start counting at 1 in Lua."),
            e("Which node gives a surprise number between 1 and 6?",
                "random", "floor", "to number", 1,
                "random (love.math.random) with minimum 1 and maximum 6 is a dice."),
            e("What does the length node return for a list with 4 items?",
                "3", "4", "5", 2,
                "length counts the items; use it for loops and hit testing."),
        }),
    } },
    { title = "Touch and keys", lessons = {
        lesson("Mouse and touch", {
            e("Which event fires when the player taps the screen?",
                "love.mousepressed", "love.load", "love.update", 1,
                "On Android a tap is a mouse press. The event receives x, y and the button."),
            e("Which value node gives the tap position inside love.mousepressed?",
                "mouse x and mouse y", "dt", "index", 1,
                "mouse x / mouse y only work inside the mouse events."),
            e("Which nodes give the mouse position at any moment?",
                "mouse x now / mouse y now", "mouse x", "key", 1,
                "The Input group reads live state: mouse x now is love.mouse.getX."),
            e("What does ui.tapped(x, y) return in this game?",
                "A colour", "A code: the answer box or button that was hit", "The file name", 2,
                "1..4 means an answer box, 10 the big button, 0 nothing."),
        }),
        lesson("The keyboard", {
            e("Which event fires when a key is pressed?",
                "love.keypressed", "love.draw", "love.resize", 1,
                "It receives key, the name of the key."),
            e("Which value node gives the pressed key inside love.keypressed?",
                "key", "mouse button", "time", 1,
                "Compare it with text: if key == \"left\"."),
            e("Which node is true while a key is held down?",
                "key down", "key", "focus", 1,
                "key down is love.keyboard.isDown; use it in love.update for smooth movement."),
            e("How do you move a circle while the right arrow is held?",
                "In love.update: if key down right then x = x + 200 * dt", "In love.load once", "With a print node", 1,
                "Update + key down + a variable is the recipe for movement."),
        }),
        lesson("Hit testing", {
            e("A button spans x 40..360, y 600..660. Which condition detects a tap on it?",
                "x > 40 and x < 360 and y > 600 and y < 660", "x == 40", "y > 600", 1,
                "Four comparisons joined with and nodes."),
            e("Why check the screen variable before hit testing?",
                "It makes the game faster", "The same tap means different things on different screens", "It saves the file", 2,
                "if screen == \"home\" then ... handles the home taps only."),
            e("How does this game avoid 4-way and nodes for every button?",
                "It does not", "ui.tapped does the geometry in Lua and returns a code", "It uses random", 2,
                "When nodes get crowded, a small Lua helper keeps the diagram readable."),
            e("The bottom button returns code 10. What decides whether it means CHECK or CONTINUE?",
                "The colour", "The screen variable", "The font", 2,
                "The same button is read differently under if screen == \"lesson\" and if screen == \"feedback\"."),
        }),
    } },
    { title = "Real games", lessons = {
        lesson("Screens and state", {
            e("How does a node game switch between screens?",
                "With a text variable such as screen = \"home\"", "By restarting the app", "By deleting nodes", 1,
                "One variable, and an if per screen in love.draw and love.mousepressed."),
            e("Where does the game keep hearts, XP and the current lesson?",
                "In variables", "In the file name", "In the catalog", 1,
                "Variables hold state; love.load gives them their starting values."),
            e("What is the feedback screen in this game for?",
                "Showing the settings", "Showing correct/wrong and the tip before continuing", "Drawing the path", 2,
                "screen = \"feedback\" after CHECK; CONTINUE moves to the next exercise."),
            e("When hearts reach 0 the game sets screen to...",
                "\"dead\"", "\"home\"", "\"load\"", 1,
                "Then TRY AGAIN resets hearts and restarts the lesson."),
        }),
        lesson("Talking to Lua", {
            e("Which node runs a function from a hand-written Lua file?",
                "call function", "love.draw", "number", 1,
                "Write game/ui:tapped and the node calls require(\"game.ui\").tapped(...)."),
            e("Which node calls a function AND uses its result?",
                "call → number / call → text", "print", "if", 1,
                "call → number gives you a value you can connect anywhere."),
            e("Why does Node Academy keep the questions in game/academy.lua?",
                "Lua is faster", "Data is easier to edit as Lua; the behaviour stays as nodes", "Nodes cannot read", 2,
                "Plain Lua for data and helpers, nodes for logic: use each where it is clearest."),
            e("Which node saves the game?",
                "call function with progress:complete", "print", "to text", 1,
                "Saving uses love.filesystem inside game/progress.lua, called from the diagram."),
        }),
        lesson("Graduate: your own game", {
            e("You want a score that goes up by 5 on every tap. Which nodes?",
                "love.mousepressed → increase variable score by 5", "love.load → print", "for → set color", 1,
                "Event, then increase variable with amount 5."),
            e("You want an enemy that moves every frame. Which nodes?",
                "love.update → set x = x + speed * dt", "love.load → random", "love.draw → to text", 1,
                "Update runs every frame; dt keeps the speed the same on every device."),
            e("You want a different background on the menu. Which nodes?",
                "if screen == \"menu\" → set color → rectangle", "for → print", "key down → vibrate", 1,
                "Decide with if, then draw."),
            e("What is the best plan before building a big diagram?",
                "Draw everything at once", "Group the screen into boxes: load, draw, input, then fill them", "Never save", 2,
                "Use groups (ORGANIZE → add group) to keep the canvas readable."),
        }),
    } },
}

-- Names of the example diagrams in examples/ (shown on the home path), and
-- the module to require for each one. An example is a complete little script:
-- requiring it replaces the love.* callbacks with the example's own, so the
-- example takes over the screen until you press Back in the app.
academy.examples = { "Hello", "Events", "Variables", "Decisions", "Loops", "Input", "Lists", "Random", "Mini game" }
local exampleFiles = { "examples/01_hello", "examples/02_events", "examples/03_variables",
    "examples/04_decisions", "examples/05_loops", "examples/06_input", "examples/07_lists",
    "examples/08_random", "examples/09_mini_game" }

function academy.unitCount() return #academy.units end

function academy.runExample(code)
    local index = math.floor(tonumber(code) or 0) - 20
    local file = exampleFiles[index]
    if not file then return false end
    require(file)
    if love.load then love.load() end
    return true
end

-- The exercise the game is currently showing.
local unit, lessonIndex, exerciseIndex = 1, 1, 1

local function clamp(n, low, high)
    if n < low then return low end
    if n > high then return high end
    return n
end

local function current()
    return academy.units[unit].lessons[lessonIndex].exercises[exerciseIndex]
end

function academy.openUnit(n)
    unit = clamp(math.floor(tonumber(n) or 1), 1, #academy.units)
    lessonIndex, exerciseIndex = 1, 1
end

function academy.openLesson(n)
    lessonIndex = clamp(math.floor(tonumber(n) or 1), 1, #academy.units[unit].lessons)
    exerciseIndex = 1
end

function academy.openExercise(n)
    exerciseIndex = clamp(math.floor(tonumber(n) or 1), 1, #academy.units[unit].lessons[lessonIndex].exercises)
end

function academy.unitTitle(n) return academy.units[clamp(math.floor(tonumber(n) or 1), 1, #academy.units)].title end
function academy.lessonTitle() return academy.units[unit].lessons[lessonIndex].title end
function academy.exerciseCount() return #academy.units[unit].lessons[lessonIndex].exercises end
function academy.question() return current().q end
function academy.optionCount() return #current().options end
function academy.option(k) return current().options[math.floor(tonumber(k) or 1)] or "" end
function academy.answer() return current().answer end
function academy.tip() return current().tip end

return academy
