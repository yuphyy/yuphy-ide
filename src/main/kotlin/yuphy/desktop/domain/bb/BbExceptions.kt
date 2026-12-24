// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import java.io.IOException

/** A failure the user can do something about. */
open class BbException(message: String, val code: String = "") : IOException(message)

/** The connection has broken in the middle; what works in bb goes on working there. */
class ConnectionLostException(message: String) : BbException(message)
