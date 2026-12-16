// Earth-2 wind demo estate.
//
// One HTTP server, on a fixed port (18790), stands in for:
//   /desk/...    Northwind Energy's own systems: wind farms, turbine models, delivery
//                commitments and the generation model.
//   /earth2/...  An NVIDIA Earth-2 hub-height wind forecast service. The nvidia/earth2-wind
//                package on Taxi Hub points at this address, which is why the port is fixed.
//
// The data is synthetic and deterministic for a given forecast start (the next whole hour, UTC).
// A high-pressure ridge over Texas becalms Llano Estacado and Coastal Bend, and briefly Red River
// Ridge, so those farms fall short of their commitments.
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.ktor.http.*
import io.ktor.server.request.*
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

val hours = 72

data class Turbine(val id: String, val name: String, val hubHeight: Int, val ratedPower: Double,
   val cutIn: Double, val ratedWindSpeed: Double, val cutOut: Double)
data class Calm(val start: Int, val end: Int, val depth: Double)
data class Farm(val id: String, val name: String, val region: String, val latitude: Double, val longitude: Double,
   val turbineModel: String, val turbineCount: Int, val counterparty: String, val baseWind: Double, val calm: Calm?)

val turbines = listOf(
   Turbine("GE-2.8-127", "GE 2.8-127", 89, 2.8, 3.0, 12.0, 25.0),
   Turbine("V150-4.2", "Vestas V150-4.2", 105, 4.2, 3.0, 11.5, 24.5),
   Turbine("SG-5.0-145", "Siemens Gamesa SG 5.0-145", 107, 5.0, 3.0, 11.0, 25.0),
).associateBy { it.id }

val farms = listOf(
   Farm("WF-01", "Llano Estacado Wind", "ERCOT", 33.9, -101.8, "GE-2.8-127", 120, "Lone Star Retail Power", 9.4, Calm(14, 50, 5.2)),
   Farm("WF-02", "Red River Ridge", "SPP", 36.6, -99.4, "V150-4.2", 60, "Plains Cooperative", 9.0, Calm(30, 48, 2.4)),
   Farm("WF-03", "Prairie Gold", "MISO", 42.6, -94.6, "GE-2.8-127", 90, "Hawkeye Municipal Utilities", 9.8, null),
   Farm("WF-04", "Medicine Bow", "WECC", 41.9, -106.2, "SG-5.0-145", 50, "Rocky Mountain Data Centers", 9.1, null),
   Farm("WF-05", "Tehachapi Pass", "CAISO", 35.1, -118.3, "V150-4.2", 40, "Golden State Grid", 9.6, null),
   Farm("WF-06", "Coastal Bend", "ERCOT", 27.8, -97.4, "GE-2.8-127", 80, "Gulf Coast Chemicals", 8.9, Calm(6, 40, 4.0)),
)
// The share of nameplate capacity each farm is contracted to deliver over the 72 hours.
val contractedCapacityFactor = 0.40

fun forecastStart(): Instant = Instant.now().truncatedTo(ChronoUnit.HOURS).plus(Duration.ofHours(1))
fun round1(d: Double) = (d * 10).roundToLong() / 10.0
fun capacityMw(f: Farm) = f.turbineCount * turbines.getValue(f.turbineModel).ratedPower
fun farmAt(lat: Double, lon: Double) = farms.firstOrNull { abs(it.latitude - lat) < 0.05 && abs(it.longitude - lon) < 0.05 }

fun windSpeeds(lat: Double, lon: Double, hubHeight: Double, model: String): List<Double> {
   val farm = farmAt(lat, lon)
   // Wind increases with height (power law, alpha 0.14, relative to 100 m).
   val base = (farm?.baseWind ?: (7.0 + abs(sin(lat * 12.9898 + lon * 78.233)) * 4)) * (hubHeight / 100.0).pow(0.14)
   val phase = lon / 15.0 // local time: winds peak overnight on the plains
   return (0 until hours).map { h ->
      var ws = base + 1.6 * sin(2 * PI * (h + phase + 3) / 24) + 0.6 * sin(h * 0.71 + lat)
      farm?.calm?.let { c -> if (h in c.start..c.end) ws -= c.depth * sin(PI * (h - c.start) / (c.end - c.start)) }
      if (model == "earth2-offshore") ws += 0.8 * sin(h * 0.37)
      round1(max(0.4, ws))
   }
}

fun powerFraction(ws: Double, t: Turbine) = when {
   ws < t.cutIn || ws >= t.cutOut -> 0.0
   ws >= t.ratedWindSpeed -> 1.0
   else -> ((ws - t.cutIn) / (t.ratedWindSpeed - t.cutIn)).pow(3)
}

fun farmJson(f: Farm) = mapOf("id" to f.id, "name" to f.name, "region" to f.region, "latitude" to f.latitude,
   "longitude" to f.longitude, "turbineModel" to f.turbineModel, "turbineCount" to f.turbineCount)

fun commitment(f: Farm): Map<String, Any> {
   val start = forecastStart()
   return mapOf("contractId" to "PPA-${f.id}", "farmId" to f.id, "counterparty" to f.counterparty,
      "periodStart" to start.toString(), "periodEnd" to start.plus(Duration.ofHours(hours.toLong())).toString(),
      "committedMwh" to (capacityMw(f) * hours * contractedCapacityFactor).roundToLong())
}

fun forecast(lat: Double, lon: Double, hubHeight: Double, model: String): Map<String, Any> {
   val start = forecastStart()
   return mapOf("latitude" to lat, "longitude" to lon, "hubHeight" to hubHeight, "model" to model,
      "issuedAt" to start.minus(Duration.ofHours(1)).toString(),
      "hours" to windSpeeds(lat, lon, hubHeight, model).mapIndexed { i, ws ->
         mapOf("validTime" to start.plus(Duration.ofHours(i.toLong())).toString(), "windSpeed" to ws)
      })
}

fun generationEstimate(f: Farm, forecastHours: List<Map<String, Any?>>): Map<String, Any?> {
   val t = turbines.getValue(f.turbineModel)
   val hourly = forecastHours.map { h ->
      val ws = h["windSpeed"].toString().toDouble()
      mapOf("validTime" to h["validTime"], "expectedMwh" to round1(f.turbineCount * t.ratedPower * powerFraction(ws, t)))
   }
   // The 12 hours with the least output: when the farm is most likely to fall behind its commitment.
   val window = 12
   val lowest = (0..(hourly.size - window).coerceAtLeast(0)).minByOrNull { start ->
      hourly.subList(start, minOf(start + window, hourly.size)).sumOf { it["expectedMwh"] as Double }
   } ?: 0
   return mapOf("farmId" to f.id, "expectedMwh" to hourly.sumOf { it["expectedMwh"] as Double }.roundToLong(),
      "lowestOutputStart" to hourly.getOrNull(lowest)?.get("validTime"),
      "lowestOutputEnd" to hourly.getOrNull(minOf(lowest + window, hourly.size - 1))?.get("validTime"),
      "hours" to hourly)
}

stack {
   val mapper = jacksonObjectMapper()
   val json = ContentType.parse("application/json")
   fun notFound(what: String) = """{"error":"$what not found"}"""

   http(port = 18790) {
      // ---- Northwind Energy's systems
      get("/desk/farms") { call ->
         call.respondText(mapper.writeValueAsString(farms.map { farmJson(it) }), json)
      }
      get("/desk/farms/{id}") { call ->
         val f = farms.firstOrNull { it.id == call.parameters["id"] }
         if (f == null) call.respondText(notFound("farm"), json, HttpStatusCode.NotFound)
         else call.respondText(mapper.writeValueAsString(farmJson(f)), json)
      }
      get("/desk/turbine-models/{id}") { call ->
         val t = turbines[call.parameters["id"]]
         if (t == null) call.respondText(notFound("turbine model"), json, HttpStatusCode.NotFound)
         else call.respondText(mapper.writeValueAsString(t), json)
      }
      get("/desk/commitments/{farmId}") { call ->
         val f = farms.firstOrNull { it.id == call.parameters["farmId"] }
         if (f == null) call.respondText(notFound("farm"), json, HttpStatusCode.NotFound)
         else call.respondText(mapper.writeValueAsString(commitment(f)), json)
      }
      post("/desk/farms/{farmId}/generation-estimate") { call ->
         val f = farms.firstOrNull { it.id == call.parameters["farmId"] }
         val text = call.receiveText()
         val body: Map<String, Any?> = mapper.readValue(text)
         @Suppress("UNCHECKED_CAST")
         val forecastHours = body["hours"] as? List<Map<String, Any?>>
         when {
            f == null -> call.respondText(notFound("farm"), json, HttpStatusCode.NotFound)
            forecastHours.isNullOrEmpty() -> call.respondText("""{"error":"a forecast with hours is required"}""", json, HttpStatusCode.BadRequest)
            else -> call.respondText(mapper.writeValueAsString(generationEstimate(f, forecastHours)), json)
         }
      }

      // ---- NVIDIA Earth-2 stand-in
      get("/earth2/{product}/forecast") { call ->
         val model = mapOf("wind" to "earth2-fourcastnet", "offshore-wind" to "earth2-offshore")[call.parameters["product"]]
         val q = call.request.queryParameters
         val lat = q["lat"]?.toDoubleOrNull()
         val lon = q["lon"]?.toDoubleOrNull()
         val hub = q["hubHeight"]?.toDoubleOrNull()
         when {
            model == null -> call.respondText(notFound("forecast product"), json, HttpStatusCode.NotFound)
            lat == null || lon == null || hub == null ->
               call.respondText("""{"error":"lat, lon and hubHeight are required"}""", json, HttpStatusCode.BadRequest)
            else -> call.respondText(mapper.writeValueAsString(forecast(lat, lon, hub, model)), json)
         }
      }
   }
}
