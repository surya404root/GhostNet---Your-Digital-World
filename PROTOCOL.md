# GhostNet link protocol, version 1

This document specifies how two GhostNet devices talk to each other. It is intended to be sufficient
for writing a compatible client (for example for iOS or a browser companion).

## 1. Transport

- TCP, default port **47474** (a random port is used if it is busy; the port is advertised).
- TLS 1.3, or TLS 1.2 where 1.3 is unavailable, with **mutual authentication**. Both sides present a
  self-signed X.509 certificate with an ECDSA P-256 key. Certificates are valid for 20 years.
- Standard CA validation does not apply. Each side verifies that the certificate is validly
  self-signed and then derives the **peer id**:

  `peer id = lowercase hex( SHA-256( DER SubjectPublicKeyInfo of the certificate ) )` (64 characters)

- A client that connects to a known device must compare the peer id with the expected one **before
  sending any application data** and abort on mismatch.

## 2. Discovery (optional)

mDNS / DNS-SD service type `_ghostnet._tcp.`, instance name `gn-<first 10 chars of peer id>`, TXT keys
`id` (full peer id), `n` (display name, max 32 chars), `v` (`1`). Discovery information is
unauthenticated and only used to find an address.

## 3. Frames

```
+---------+-----------------+----------------------+
| type u8 | length u32 (BE) | payload (length bytes)|
+---------+-----------------+----------------------+
```

Maximum payload: 131 072 bytes. Larger frames terminate the session. Integers are big-endian.
Strings are `u16 length` + UTF-8 bytes. A `uuid` is 16 bytes (most significant half first).

| Type | Name | Payload |
| --- | --- | --- |
| 0x01 | HELLO | `u8 version(1)`, `str displayName`, `i32 listenPort` |
| 0x02 | PAIR_REQUEST | `16 bytes token`, `str displayName` |
| 0x03 | PAIR_ACCEPT | empty |
| 0x04 | PAIR_REJECT | empty |
| 0x05 | PING | `i64 nanoTime` |
| 0x06 | PONG | echo of PING payload |
| 0x10 | MESSAGE | `uuid id`, `i32 ttlSeconds (0 = none)`, `str text` (at most 8 KiB UTF-8) |
| 0x11 | MESSAGE_ACK | `uuid id` |
| 0x20 | FILE_OFFER | `uuid id`, `u8 purpose`, `str name`, `i64 size` |
| 0x21 | FILE_ACCEPT | `uuid id` |
| 0x22 | FILE_REJECT | `uuid id` |
| 0x23 | FILE_CHUNK | `uuid id`, then up to 65 536 data bytes |
| 0x24 | FILE_END | `uuid id`, `32 bytes SHA-256 of the file` |
| 0x25 | FILE_RESULT | `uuid id`, `u8 ok (1/0)` |
| 0x26 | FILE_CANCEL | `uuid id` |
| 0x40 | VAULT_LIST | `uuid requestId` |
| 0x41 | VAULT_LIST_RESP | `uuid requestId`, `i64 usedBytes`, `i64 freeBytes`, `i32 count`, then `count` x (`str name`, `i64 size`, `i64 modifiedMillis`) |
| 0x42 | VAULT_GET | `uuid requestId`, `str name` |
| 0x43 | VAULT_DELETE | `uuid requestId`, `str name` |
| 0x44 | VAULT_OK | `uuid requestId` |
| 0x4F | VAULT_ERROR | `uuid requestId`, `str message` |

Unknown frame types are ignored.

## 4. Session establishment

1. After the TLS handshake both sides immediately send **HELLO** and read the other's HELLO.
   Version must equal 1.
2. If the peer id is in the receiver's trusted list, the session is ready.
3. Otherwise the connecting device must send **PAIR_REQUEST** within 15 seconds (see section 5). Any
   other frame closes the connection.

Only one session per peer id is kept. If both devices connect at the same time, the session initiated
by the device with the **lexicographically lower peer id** is kept and the other is closed.

An idle session is closed after 90 seconds without any frame; devices send PING every 25 seconds.

## 5. Pairing

1. The inviter creates a random 16-byte token valid for 10 minutes and single use, and shows an
   invitation: `ghostnet://invite?v=1&id=<peerId>&n=<base64url name>&h=<ipv4,...>&p=<port>&t=<base64url token>&e=<expiry epoch seconds>`
2. The invitee connects to one of the addresses, checks the peer id from the invitation during the TLS
   handshake, and sends PAIR_REQUEST with the token.
3. The inviter checks the token, shows the invitee's name and fingerprint to the user and waits up to
   60 seconds for approval. It answers PAIR_ACCEPT or PAIR_REJECT.
4. On acceptance both sides store the other's peer id as trusted. New devices have **no vault access**.

A PAIR_REQUEST from an already-trusted device is answered with PAIR_ACCEPT.

## 6. Messaging

MESSAGE is idempotent: the receiver stores it once per `id` and always answers MESSAGE_ACK. A sender
keeps a message *queued* until it has been written to a live session and *delivered* once the ACK
arrives. `ttlSeconds` asks the receiver to delete the message that long after receipt.

## 7. File transfer

`purpose`: 0 = share, 1 = vault upload, 2 = vault download.

1. Sender: FILE_OFFER. Receiver: FILE_ACCEPT or FILE_REJECT.
   - purpose 0: the receiver's user must approve.
   - purpose 1: accepted only if vault host mode is on and the sender is authorized.
   - purpose 2: accepted only if the receiver requested it with VAULT_GET (the VAULT_GET request id is the file id).
2. After FILE_ACCEPT the sender streams FILE_CHUNK frames, then FILE_END with the SHA-256 of all bytes.
3. The receiver checks the byte count and the hash and answers FILE_RESULT.
4. Either side may send FILE_CANCEL at any time.

At most 8 transfers are active per device. Received names are sanitized to a single path component.

## 8. Limits and abuse protection

- Frames other than FILE_CHUNK are limited to 200 per 10 seconds per session.
- Unpaired connections are limited to 10 per minute per source address.
- Offers beyond the transfer limit, or exceeding free space, are rejected.
- Malformed frames close the session.

## 9. Vault file format (at rest, informative)

`"GV01" | salt(16) | repeated [ length u32 | AES-256-GCM ciphertext+tag ]`, chunks of 64 KiB, key =
HKDF-SHA256(masterKey, salt, "ghostvault-file-v1"), nonce = 4 zero bytes + 64-bit chunk counter, AAD =
chunk counter + last-chunk flag.
