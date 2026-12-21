## Demo Video

Watch the Three Card Poker application demo:

https://github.com/user-attachments/assets/b76c1626-87fa-4d25-bb94-307e6a784561

# 3-Card Poker NETWORKED

This app turns the Three Card Poker game into two JavaFX programs that talk over TCP sockets
The server (`dealerd`) deals the cards, ranks the hands and pays out. Each client (`poker-term`) is one player

Java 25, JavaFX 25, FXML, CSS and Maven. Networking uses `ServerSocket` and `Socket`

## App layout

```
pom.xml            parent pom, builds the three modules
poker-common/      the message format shared by both programs (Message, Protocol, ProtocolException)
poker-server/      the server
  poker.model, poker.logic, poker.service   Project 2 game code
  poker.server.net        PokerServer and ClientHandler
  poker.server.registry   ClientRegistry and ClientInfo
  poker.server.game       GameCoordinator and PlayerSession
  poker.server.ui         ServerApp and ServerController
poker-client/      the client
  poker.ui                PokerClientApp, ScreenNavigator, CardViews, Animations, Money, Theme
  poker.controller        ConnectController, GameController, ResultsController, RulesController
  poker.client.model      GameStateModel, ClientPhase, CardView, RoundResultView
  poker.client.net        NetworkService, NetworkListener, SocketNetworkService, ServerMessageDispatcher
  src/test                ClientUiTest and MockNetworkService
docs/              Text Translations(protocols).md and the final UML diagrams
```

The client does not depend on the server module. It has no Card, Deck, ThreeCardLogic or payout code

## Build and run

/*~You need JDK 25 and Maven~*/

```
mvn clean
mvn install -DskipTests // solely for testing purposes- not necessary
mvn -pl poker-server javafx:run
mvn -pl poker-client javafx:run
```

Run the server first and press 'START SERVER'. Run the client command again in a new terminal for any extra client

Run all tests with `mvn test`. Run only the client TestFX tests with `mvn -pl poker-client test`
To run the TestFX tests without opening windows, add `-Pheadless` ;)

## Demo steps

1. Start the server and press START SERVER. The window shows RUNNING and the port 5000
2. Start three clients. Give each a different name and press CONNECT
3. The server window lists all three clients and shows a count of 3
4. In each client, set the wagers, press DEAL, then press Play or Fold
5. Press Disconnect on one client. The server list drops it and the other two keep playing
6. Start a client again with the same name. It joins as a new player
7. Press STOP SERVER. Every client shows the connection lost dialog

## Protocol

The messages are described in ["Text Translations(protocols).md"](docs/"Text Translations(protocols).md")
Each message is one line of text in the form `TYPE|arg|arg`

## Tests

| Test class |> What it checks |
|------------|-----------------|
| `ClientUiTest` |> connect screen input, moving between screens, betting controls, server errors, failed connect, lost connection dialog |
| `ClientRegistryTest` |> ids, duplicate names, removing clients, many threads using the registry at once |
| `GameCoordinatorTest` |> which requests are allowed in each phase, wager checks, fold and play results |
| `PokerServerIntegrationTest` |> real sockets: a full round, bad input, duplicate names, three clients, stopping the server |
| `MessageTest` |> reading and writing messages |

## Changes to the app code

* `Card`, `Deck`, `Dealer`, `Player`, `ThreeCardLogic`, `GameService`, `GamePhase`, `RoundResult`, `Animations`, `Money` and `Theme` are unchanged
  The server creates one `GameService` for each client
* `CardViews`, `ScreenNavigator`, `ResultsController` and `RulesController` were edited. The changes have a `subtle/new/some text change` comment
* `PokerApp` became `PokerClientApp` and `WelcomeController` became `ConnectController`
* `GameController` was rewritten so that it sends requests and shows what the server replies
  The second player panel was removed because each client is one player
* `welcome.fxml` became `connect.fxml` and now has host, port and name fields
* `game.fxml` and `results.fxml` keep the same layout. They now have a Disconnect button, a connection label and a protocol box
* `casino.css` and `light.css` have a new block at the end for the new labels and messages

## Changes from the Part 1 design

* `PlayerSession` uses the existing `GameService` and does not repeat its phases
* The controllers reach the network through `ScreenNavigator` and not directly
* `NetworkListener` has no `onConnected()` method because WELCOME is handled like any other message
* `ServerEventListener` has a new `onClientUpdated()` method
* `STATE` contains the phase, total winnings, ante and pair plus

## Limits

* A client that disconnects loses its game. Joining again starts a new game with winnings of $0
* The server starts one thread for each client and has no limit on clients
