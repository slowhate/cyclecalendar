package com.example.cyclecalendar.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

// Прямая передача данных между двумя телефонами в одной Wi-Fi сети.
// Протокол: приёмник первой строкой отправляет PIN; если совпал —
// источник отвечает одним JSON (формат файлового экспорта), иначе "WRONG_PIN".
object WifiSync {
    const val PORT = 8777

    // Активный сервер. Храним ссылку, чтобы уметь закрыть его извне:
    // блокирующий accept() не прерывается отменой корутины,
    // но закрывается закрытием сокета — accept выбросит исключение и цикл завершится.
    @Volatile
    private var activeServer: ServerSocket? = null

    // Локальный IPv4-адрес устройства в Wi-Fi сети — его показывает «источник»
    fun localIp(): String? {
        val nis = NetworkInterface.getNetworkInterfaces() ?: return null
        while (nis.hasMoreElements()) {
            val addrs = nis.nextElement().inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) {
                    return addr.hostAddress
                }
            }
        }
        return null
    }

    // Режим «источника»: слушает порт, проверяет PIN, отдаёт JSON.
    // Остановка — через stopServer(): закрытие сокета прерывает accept().
    suspend fun serve(pin: String, getJson: () -> String) {
        withContext(Dispatchers.IO) {
            val server = ServerSocket()
            server.reuseAddress = true
            server.bind(InetSocketAddress(PORT))
            activeServer = server
            try {
                while (true) {
                    // Закрытие сокета (stopServer) выводит accept() из ожидания
                    val socket = try {
                        server.accept()
                    } catch (e: Exception) {
                        break // сервер остановлен — выходим из цикла
                    }
                    try {
                        socket.soTimeout = 5000
                        val reader = BufferedReader(
                            InputStreamReader(socket.getInputStream(), Charsets.UTF_8)
                        )
                        val receivedPin = reader.readLine()?.trim().orEmpty()
                        val writer = PrintWriter(
                            OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8), true
                        )
                        if (receivedPin == pin && pin.isNotBlank()) {
                            writer.println(getJson())
                        } else {
                            writer.println("WRONG_PIN")
                        }
                    } catch (_: Exception) {
                        // сбой одного соединения не глушит сервер
                    } finally {
                        socket.close()
                    }
                }
            } finally {
                activeServer = null
                server.close()
            }
        }
    }

    // Остановка сервера: закрывает активный сокет, accept() завершится с ошибкой
    fun stopServer() {
        activeServer?.close()
        activeServer = null
    }

    // Режим «приёмника»: подключается к источнику, отправляет PIN, получает JSON
    suspend fun fetch(ip: String, pin: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val socket = Socket()
            socket.connect(InetSocketAddress(ip.trim(), PORT), 5000)
            socket.soTimeout = 15000
            PrintWriter(
                OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8), true
            ).println(pin.trim())
            val text = BufferedReader(
                InputStreamReader(socket.getInputStream(), Charsets.UTF_8)
            ).readText().trim()
            when {
                text == "WRONG_PIN" -> Result.failure(IllegalStateException("Неверный PIN"))
                text.isEmpty() -> Result.failure(IllegalStateException("Источник не передал данные"))
                else -> Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
