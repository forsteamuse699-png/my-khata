        var received = 0.0
        readableDatabase.rawQuery(
            "SELECT kind, SUM(amount) FROM tx WHERE substr(day,1,7)=? GROUP BY kind",
            arrayOf(month)
        ).use { c ->
            while (c.moveToNext()) {
                val amount = c.getDouble(1)
                when (c.getString(0)) {
                    "Expense" -> expense += amount
                    "Given" -> given += amount
                    "Received" -> received += amount
                }
            }
        }
        return Triple(expense, given, received)
    }

    fun rows(limit: Int = 100): List<Array<String>> {
        val out = mutableListOf<Array<String>>()
        readableDatabase.rawQuery(
            "SELECT title,COALESCE(person,''),kind,amount,mode,day,COALESCE(note,'') FROM tx ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(arrayOf(
                c.getString(0), c.getString(1), c.getString(2),
                c.getDouble(3).toString(), c.getString(4), c.getString(5), c.getString(6)
            ))
        }
        return out
    }

    fun personRows(name: String): List<Array<String>> {
        val out = mutableListOf<Array<String>>()
        readableDatabase.rawQuery(
            "SELECT title,kind,amount,day,COALESCE(note,'') FROM tx WHERE person=? ORDER BY id DESC",
            arrayOf(name)
        ).use { c ->
            while (c.moveToNext()) out.add(arrayOf(c.getString(0), c.getString(1), c.getDouble(2).toString(), c.getString(3), c.getString(4)))
        }
        return out
    }

    fun personBalance(name: String): Double {
        readableDatabase.rawQuery(
            "SELECT kind,SUM(amount) FROM tx WHERE person=? AND kind IN ('Given','Received') GROUP BY kind",
