package phase0

import java.io.File

fun main(args: Array<String>) {
    when (args[0]) {
        // gen <engine> <dir> <books>
        "gen" -> {
            val dir = scratch(args[2])
            App(dir, args[1]).use { fill(it, args[3].toInt()) }
            println("errors while generating: ${takeErrors().take(5)}")
        }
        "queries" -> runQueries(File(args[1]), args[2], args.drop(3))
        "like" -> likeTest()
        "writes" -> writesTest(File(args[1]), args.drop(2))
        "upgrades" -> upgradesTest()
        "tx" -> txTest(args[1])
        "types" -> { typesTest(); appTypes(File(args[1])) }
        "writer" -> writer(File(args[1]), args[2], args[3], args[4], args[5].toInt())
        // kill <base> <engine> <mode> <journal> <times>
        "kill" -> killTest(File(args[1]), args[2], args[3], args[4], args[5].toInt())
        "two" -> twoTest(File(args[1]))
        "peer" -> peer(File(args[1]), args[2], args[3].toInt())
        "speed" -> speed(args[1], File(args[2]))
        "info" -> info(args.drop(1))
        "save" -> saveOnly(args[1], File(args[2]), File(args[3]), args[4].toInt(), args[5] == "one")
        "commits" -> commits(File(args[1]))
        "compat" -> compatTest(File(args[1]), args[2])
        else -> error("unknown: ${args[0]}")
    }
}
