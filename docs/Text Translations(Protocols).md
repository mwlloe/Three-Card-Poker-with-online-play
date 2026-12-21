# communication protocol / translation text

text based, over one TCP connection per client

* **Boundary:** one message per line. The line ends with '\n' (a trailing '\r' is tolerated)
* **Format:** `TYPE|arg1|arg2|...` Fields are separated by "|". The type is upper case letters and '_'
* **Encoding:** UTF-8. A line may be at most **512 characters**; a longer one is rejected as malformed
* **Reserved characters:** '|', '\n' and '\r' can never appear inside an argument. Free text (error messages) is sanitized first ("|" becomes "/")
* **Cards:** rank + suit letter, comma separated: "QS,10H,7C" (suits "C D H S", ranks "2-10 J Q K A")
* **Money:** whole dollars. In 'RESULT' amounts are signed ('+10' won, '-5' lost, '0' returned / not placed)
* Both programs use the same class ("poker.protocol.Message") to read and write messages, so there is one definition of the format

## << client to server <<

| Message | Meaning | Allowed when |
|---------|---------|--------------|
| `JOIN\|name` | join with a player name (1-16 of 'A-Z a-z 0-9 _', unique, case-insensitive) | first message on a connection |
| `BET\|ante\|pairPlus` | ante '$5-$25' and pair plus '$0' or '$5-$25', all in '$5' steps | phase "AWAITING_BET" |
| `PLAY` | place the play wager (equal to the ante) | phase "AWAITING_DECISION" |
| `FOLD` | fold (ante and pair plus are lost) | phase "AWAITING_DECISION" |
| `NEW_ROUND` | start another round (winnings are kept) | phase "ROUND_OVER" |
| `QUIT` | leave | any time |

## >> server to client >>

| Message | Meaning |
|---------|---------|
| `WELCOME\|id` | JOIN accepted. "id" is the client id (101, 102, ... never reused during one server run) |
| `STATE\|phase\|totalWinnings\|ante\|pairPlus` | current phase ('AWAITING_BET', 'AWAITING_DECISION', `ROUND_OVER`), cumulative winnings and the wagers accepted for this round (0 when none) |
| `CARDS\|c1,c2,c3` | the player's own three cards. Sent only to that player |
| `RESULT\|outcome\|dealerCards\|dealerRank\|dealerQualifies\|playerRank\|ante\|play\|pairPlus\|anteResult\|playResult\|pairPlusResult\|roundTotal\|totalWinnings` | the finished round. "outcome" is 'WIN', 'LOSS', 'PUSH', "FOLDED" or "DEALER_DID_NOT_QUALIFY"; ranks are readable text such as 'Pair'; 'dealerQualifies' is 'true' / 'false' |
| `ERROR\|code\|text` | the request was rejected. Nothing changed on the server |
| `GOODBYE` | answer to 'QUIT'; the server then closes the connection |

### ERROR codes !

| Code | Cause |
|------|-------|
| `MALFORMED` | not a valid line (empty, too long, bad type) or wrong number of arguments |
| `UNKNOWN_COMMAND` | valid line but not a command the server knows |
| `NOT_JOINED` | a request before 'JOIN' succeeded |
| `ALREADY_JOINED` | a second 'JOIN' on the same connection |
| `BAD_NAME` / `NAME_TAKEN` | 'JOIN' refused. The server sends the error and then closes the connection |
| `BAD_PHASE` | the request is not allowed in the current phase |
| `BAD_WAGER` | wagers outside the allowed range / steps, or not numbers |
| `INTERNAL` | unexpected server-side problem while handling the request (the connection stays open) |

after every rejected in-session request the server sends "ERROR" **followed by the current 'STATE'**, so the client can re-sync its screen

## message flow

```
client > JOIN|alex                 server < WELCOME|101
                                   server < STATE|AWAITING_BET|0|0|0
client > BET|10|5                  server < CARDS|QS,QD,7C
                                   server < STATE|AWAITING_DECISION|0|10|5
client > PLAY                      server < RESULT|WIN|KH,9C,4D|High Card|true|Pair|10|10|5|10|10|5|25|25
client > NEW_ROUND                 server < STATE|AWAITING_BET|25|0|0
client > QUIT                      server < GOODBYE        (then the server closes the socket)
```

## server phase machine

```
JOIN ok --> AWAITING_BET --BET--> AWAITING_DECISION --PLAY/FOLD--> ROUND_OVER --NEW_ROUND--> AWAITING_BET
```
any other request in a phase is answered with 'ERROR|BAD_PHASE|...' and changes nothing

## super(special) cases

* **Malformed input** never ends the connection or the server: the reply is 'ERROR|MALFORMED|...' and the server keeps reading
* **No JOIN:** a connection that does not send 'JOIN' within 30 s is closed
* **Disconnection without QUIT** (crash, cable): the handler thread sees end-of-stream or an 'IOException', removes the client from the registry, and the server window shows the client leaving
* **Server stop:** the server closes every client socket; clients see end-of-stream and show *connection lost*