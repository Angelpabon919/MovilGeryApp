package com.example.molvigeryapp.ui.cuidador.camara

import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.example.molvigeryapp.R
import com.example.molvigeryapp.data.model.Camara
import com.example.molvigeryapp.data.model.Habitacion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder


class MonitoreoCamarasFragment : Fragment() {

    private val viewModel: MonitoreoCamarasViewModel by viewModels()

    private lateinit var spinnerHabitaciones: Spinner
    private lateinit var spinnerCamaras: Spinner

    private lateinit var tvTotalCamaras: TextView
    private lateinit var tvCamarasActivas: TextView
    private lateinit var tvCamarasDesconectadas: TextView
    private lateinit var tvNombreCamara: TextView
    private lateinit var tvHabitacionCamara: TextView
    private lateinit var tvEstadoConexion: TextView
    private lateinit var tvEstadoVideo: TextView
    private lateinit var imagenVideoCamara: ImageView
    private lateinit var contenedorSinVideo: View

    @Volatile
    private var generacionVideo = 0

    private var tareaVideo: Job? = null
    @Volatile
    private var conexionVideo: HttpURLConnection? = null

    // Stream MJPEG publicado por el contenedor de IA en RunPod.
    private val servidorVideoBase =
        "https://fpu49ktamf585d-8081.proxy.runpod.net"

    private var camaraActual: Camara? = null
    private lateinit var tvEstadoGeneral: TextView

    private lateinit var recyclerOtrasCamaras: androidx.recyclerview.widget.RecyclerView
    private lateinit var tvSinOtrasCamaras: TextView
    private lateinit var adaptadorOtrasCamaras: MonitoreoCamaraAdapter

    private var idCamaraSeleccionada: Int? = null

    private var listaHabitaciones: List<Habitacion> = emptyList()
    private var listaCamaras: List<Camara> = emptyList()
    private var camarasFiltradas: List<Camara> = emptyList()

    private var cargandoHabitaciones = false
    private var cargandoCamaras = false

    override fun onStart() {
        super.onStart()
        camaraActual?.let { iniciarVideo(it) }
    }

    override fun onStop() {
        detenerVideo()
        super.onStop()
    }

    override fun onDestroyView() {
        detenerVideo()
        if (::imagenVideoCamara.isInitialized) {
            imagenVideoCamara.setImageDrawable(null)
        }
        super.onDestroyView()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(
            R.layout.fragment_monitoreo_camaras,
            container,
            false
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        inicializarVistas(view)
        configurarBotonVolver(view)
        configurarSelectores()
        configurarOtrasCamaras()
        observarDatos()

        viewModel.cargarDatos()
    }

    private fun inicializarVistas(view: View) {
        spinnerHabitaciones = view.findViewById(R.id.spinnerHabitaciones)
        spinnerCamaras = view.findViewById(R.id.spinnerCamaras)

        tvTotalCamaras = view.findViewById(R.id.tvTotalCamaras)
        tvCamarasActivas = view.findViewById(R.id.tvCamarasActivas)
        tvCamarasDesconectadas =
            view.findViewById(R.id.tvCamarasDesconectadas)

        tvNombreCamara = view.findViewById(R.id.tvNombreCamara)
        tvHabitacionCamara = view.findViewById(R.id.tvHabitacionCamara)
        tvEstadoConexion = view.findViewById(R.id.tvEstadoConexion)
        tvEstadoVideo = view.findViewById(R.id.tvEstadoVideo)
        imagenVideoCamara = view.findViewById(R.id.imagenVideoCamara)
        contenedorSinVideo = view.findViewById(R.id.contenedorSinVideo)
        tvEstadoGeneral = view.findViewById(R.id.tvEstadoGeneralMonitoreo)

        recyclerOtrasCamaras =
            view.findViewById(R.id.recyclerOtrasCamaras)

        tvSinOtrasCamaras =
            view.findViewById(R.id.tvSinOtrasCamaras)


    }

    private fun configurarBotonVolver(view: View) {
        view.findViewById<View>(R.id.btnVolverMonitoreo)
            .setOnClickListener {
                parentFragmentManager.popBackStack()
            }
    }

    private fun configurarSelectores() {
        spinnerHabitaciones.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    if (cargandoHabitaciones) return

                    val habitacion = listaHabitaciones.getOrNull(position - 1)

                    if (position == 0) {
                        filtrarCamaras(null)
                    } else {
                        filtrarCamaras(habitacion?.idHabitacion)
                    }
                }

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) = Unit
            }

        spinnerCamaras.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    if (cargandoCamaras) return

                    camarasFiltradas.getOrNull(position)?.let {
                        mostrarCamaraSeleccionada(it)
                    }
                }

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) = Unit
            }
    }

    private fun observarDatos() {
        viewModel.habitaciones.observe(viewLifecycleOwner) { habitaciones ->
            listaHabitaciones = habitaciones

            val opciones = listOf("Selecciona una habitación") +
                    habitaciones.map { "${it.nombre} · ${it.numero}" }

            cargandoHabitaciones = true

            spinnerHabitaciones.adapter = ArrayAdapter(
                requireContext(),
                android.R.layout.simple_spinner_item,
                opciones
            ).also {
                it.setDropDownViewResource(
                    android.R.layout.simple_spinner_dropdown_item
                )
            }

            spinnerHabitaciones.setSelection(0)
            cargandoHabitaciones = false

            filtrarCamaras(null)
        }

        viewModel.camaras.observe(viewLifecycleOwner) { camaras ->
            listaCamaras = camaras

            tvTotalCamaras.text = camaras.size.toString()
            tvCamarasActivas.text = camaras.count { it.estado }.toString()
            tvCamarasDesconectadas.text =
                camaras.count { !it.estado }.toString()

            actualizarEstadoGeneral()
            filtrarCamaras(
                listaHabitaciones.getOrNull(
                    spinnerHabitaciones.selectedItemPosition - 1
                )?.idHabitacion
            )
        }

        viewModel.cargando.observe(viewLifecycleOwner) { cargando ->
            if (cargando) {
                tvEstadoGeneral.text = "● Cargando cámaras..."
            } else {
                actualizarEstadoGeneral()
            }
        }

        viewModel.error.observe(viewLifecycleOwner) { error ->
            if (!error.isNullOrBlank()) {
                Toast.makeText(
                    requireContext(),
                    error,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun filtrarCamaras(idHabitacion: Int?) {
        camarasFiltradas = if (idHabitacion == null) {
            listaCamaras
        } else {
            listaCamaras.filter {
                it.idHabitacion == idHabitacion
            }
        }

        val opciones = if (camarasFiltradas.isEmpty()) {
            listOf("No hay cámaras registradas en esta habitación")
        } else {
            camarasFiltradas.map { it.nombre }
        }

        cargandoCamaras = true

        spinnerCamaras.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            opciones
        ).also {
            it.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
            )
        }

        spinnerCamaras.setSelection(0)
        cargandoCamaras = false

        val primeraCamara = camarasFiltradas.firstOrNull()

        if (primeraCamara != null) {
            mostrarCamaraSeleccionada(primeraCamara)
        } else {
            mostrarSinCamara()
        }
    }

    private fun mostrarCamaraSeleccionada(camara: Camara) {
        camaraActual = camara
        tvNombreCamara.text = camara.nombre
        idCamaraSeleccionada = camara.idCamara
        actualizarOtrasCamaras()

        val habitacion = listaHabitaciones.firstOrNull {
            it.idHabitacion == camara.idHabitacion
        }

        tvHabitacionCamara.text = habitacion?.let {
            "Habitación: ${it.nombre} · ${it.numero}"
        } ?: "Habitación: sin asignar"

        tvEstadoConexion.text = if (camara.estado) {
            "Estado registrado: activa · Transmisión pendiente de comprobar"
        } else {
            "Estado registrado: inactiva"
        }

        if (camara.estado) {
            iniciarVideo(camara)
        } else {
            detenerVideo()
            mostrarMensajeVideo("Esta cámara está registrada como inactiva")
        }
    }

    private fun mostrarSinCamara() {
        camaraActual = null
        detenerVideo()
        tvNombreCamara.text = "Cámara no disponible"
        tvHabitacionCamara.text = "Habitación: sin cámaras registradas"
        tvEstadoConexion.text = "Estado: sin cámara disponible"
        mostrarMensajeVideo("No hay cámaras registradas para esta selección")
        idCamaraSeleccionada = null
        actualizarOtrasCamaras()
    }

    private fun mostrarMensajeVideo(mensaje: String) {
        if (!isAdded || !::imagenVideoCamara.isInitialized) return
        imagenVideoCamara.setImageDrawable(null)
        imagenVideoCamara.visibility = View.GONE
        contenedorSinVideo.visibility = View.VISIBLE
        tvEstadoVideo.text = mensaje
    }

    private fun detenerVideo() {
        generacionVideo++
        tareaVideo?.cancel()
        tareaVideo = null

        try {
            conexionVideo?.disconnect()
        } catch (_: Exception) {
        }
        conexionVideo = null

        if (::imagenVideoCamara.isInitialized) {
            imagenVideoCamara.setImageDrawable(null)
            imagenVideoCamara.visibility = View.GONE
        }
        if (::contenedorSinVideo.isInitialized) {
            contenedorSinVideo.visibility = View.VISIBLE
        }
    }

    private fun iniciarVideo(camara: Camara) {
        Log.d(
            "GerIAppMJPEG",
            "iniciarVideo: id=${camara.idCamara}, nombre=${camara.nombre}, activa=${camara.estado}"
        )

        detenerVideo()

        if (!camara.estado || !isAdded || view == null) {
            mostrarMensajeVideo("La cámara está registrada como inactiva")
            return
        }

        val generacion = generacionVideo
        val contexto = context ?: return

        imagenVideoCamara.setImageDrawable(null)
        imagenVideoCamara.visibility = View.VISIBLE
        contenedorSinVideo.visibility = View.GONE
        tvEstadoConexion.text = "Conectando con servidor de IA..."
        tvEstadoVideo.text = "Esperando fotogramas..."

        tareaVideo = viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // El backend identifica la cámara por su nombre exacto.
                    val nombreCodificado = URLEncoder.encode(camara.nombre, "UTF-8")
                        .replace("+", "%20")
                    val urlStream = "$servidorVideoBase/video?camara=$nombreCodificado"

                    Log.d("GerIAppMJPEG", "URL stream: $urlStream")

                    val conexion = (URL(urlStream).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 20000
                        requestMethod = "GET"
                        setRequestProperty("Accept", "multipart/x-mixed-replace")
                        setRequestProperty("Cache-Control", "no-cache")
                    }

                    conexionVideo = conexion
                    conexion.connect()

                    val codigo = conexion.responseCode
                    if (codigo != HttpURLConnection.HTTP_OK) {
                        throw IllegalStateException("El servidor respondió HTTP $codigo")
                    }

                    val tipoContenido = conexion.contentType.orEmpty()
                    Log.d("GerIAppMJPEG", "HTTP $codigo; Content-Type=$tipoContenido")

                    val entrada = conexion.inputStream
                    var dentroImagen = false
                    val bytesImagen = ByteArrayOutputStream()
                    var byteAnterior = -1

                    while (generacion == generacionVideo && isActiveForVideo()) {
                        val byteActual = entrada.read()
                        if (byteActual == -1) {
                            throw IllegalStateException("El stream se cerró")
                        }

                        // JPEG inicia con FF D8 y termina con FF D9.
                        if (!dentroImagen) {
                            if (byteAnterior == 0xFF && byteActual == 0xD8) {
                                dentroImagen = true
                                bytesImagen.reset()
                                bytesImagen.write(0xFF)
                                bytesImagen.write(0xD8)
                            }
                        } else {
                            bytesImagen.write(byteActual)

                            if (byteAnterior == 0xFF && byteActual == 0xD9) {
                                val jpeg = bytesImagen.toByteArray()
                                dentroImagen = false
                                bytesImagen.reset()

                                val bitmap = BitmapFactory.decodeByteArray(
                                    jpeg,
                                    0,
                                    jpeg.size
                                )

                                if (bitmap != null && generacion == generacionVideo) {
                                    withContext(Dispatchers.Main) {
                                        if (generacion == generacionVideo && isAdded) {
                                            imagenVideoCamara.setImageBitmap(bitmap)
                                            imagenVideoCamara.visibility = View.VISIBLE
                                            contenedorSinVideo.visibility = View.GONE
                                            tvEstadoConexion.text = "Transmisión conectada"
                                            tvEstadoVideo.text = "Video en vivo"
                                        } else {
                                            bitmap.recycle()
                                        }
                                    }
                                }
                            }
                        }

                        byteAnterior = byteActual
                    }

                    entrada.close()
                    conexion.disconnect()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("GerIAppMJPEG", "Error al recibir stream", error)

                if (generacion == generacionVideo && isAdded) {
                    withContext(Dispatchers.Main) {
                        tvEstadoConexion.text = "Video desconectado"
                        mostrarMensajeVideo(
                            "No se pudo recibir el video: ${error.message ?: "error desconocido"}"
                        )
                    }
                }
            } finally {
                if (generacion == generacionVideo) {
                    try {
                        conexionVideo?.disconnect()
                    } catch (_: Exception) {
                    }
                    conexionVideo = null
                }
            }
        }
    }

    // Evita continuar leyendo cuando la tarea fue cancelada o el fragmento dejó de estar activo.
    private fun isActiveForVideo(): Boolean {
        return isAdded && view != null
    }

    private fun actualizarEstadoGeneral() {
        tvEstadoGeneral.visibility= View.GONE
        }
    private fun configurarOtrasCamaras() {
        adaptadorOtrasCamaras = MonitoreoCamaraAdapter { camara ->
            seleccionarCamaraDesdeLista(camara)
        }

        recyclerOtrasCamaras.layoutManager =
            androidx.recyclerview.widget.LinearLayoutManager(requireContext())

        recyclerOtrasCamaras.adapter = adaptadorOtrasCamaras
    }

    private fun seleccionarCamaraDesdeLista(camara: Camara) {
        val posicionHabitacion = listaHabitaciones.indexOfFirst {
            it.idHabitacion == camara.idHabitacion
        }

        if (posicionHabitacion >= 0) {
            spinnerHabitaciones.setSelection(posicionHabitacion + 1)

            // Esperar a que se actualice el filtro de cámaras.
            spinnerHabitaciones.post {
                val posicionCamara = camarasFiltradas.indexOfFirst {
                    it.idCamara == camara.idCamara
                }

                if (posicionCamara >= 0) {
                    spinnerCamaras.setSelection(posicionCamara)
                } else {
                    mostrarCamaraSeleccionada(camara)
                }
            }
        } else {
            spinnerHabitaciones.setSelection(0)
            mostrarCamaraSeleccionada(camara)
        }
    }





    private fun actualizarOtrasCamaras() {
        val otrasCamaras = listaCamaras.filter {
            it.idCamara != idCamaraSeleccionada
        }

        adaptadorOtrasCamaras.actualizarDatos(
            otrasCamaras,
            listaHabitaciones
        )

        tvSinOtrasCamaras.visibility =
            if (otrasCamaras.isEmpty()) View.VISIBLE else View.GONE

        recyclerOtrasCamaras.visibility =
            if (otrasCamaras.isEmpty()) View.GONE else View.VISIBLE
    }

}
