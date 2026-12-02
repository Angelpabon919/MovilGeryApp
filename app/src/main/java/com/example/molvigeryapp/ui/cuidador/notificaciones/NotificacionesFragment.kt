package com.example.molvigeryapp.ui.cuidador.notificaciones

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.molvigeryapp.data.model.Notificacion
import com.example.molvigeryapp.data.repository.NotificacionesRepository
import com.example.molvigeryapp.databinding.FragmentNotificacionesCuidadorBinding
import com.example.molvigeryapp.ui.encargado.notificaciones.NotificacionAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NotificacionesFragment : Fragment() {

    // =====================================================
    // VIEW BINDING
    // =====================================================

    private var _binding: FragmentNotificacionesCuidadorBinding? = null

    private val binding get() = _binding!!

    // =====================================================
    // VARIABLES
    // =====================================================

    private lateinit var notificacionAdapter: NotificacionAdapter

    private var notificacionesActuales: List<Notificacion> = emptyList()

    private var marcandoTodas = false

    companion object {
        private const val TAG = "NOTIFICACIONES_CUIDADOR"
        private const val INTERVALO_ACTUALIZACION = 1000L
    }

    // =====================================================
    // ON CREATE VIEW
    // =====================================================

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding = FragmentNotificacionesCuidadorBinding.inflate(
            inflater,
            container,
            false
        )

        return binding.root
    }

    // =====================================================
    // ON VIEW CREATED
    // =====================================================

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        // Ocultar contador hasta recibir datos reales.
        binding.txtCantidadNoLeidas.visibility = View.GONE

        configurarBotonVolver()

        configurarRecyclerView()

        configurarBotonMarcarTodasLeidas()

        iniciarActualizacionAutomatica()
    }

    // =====================================================
    // BOTÓN VOLVER
    // =====================================================

    private fun configurarBotonVolver() {

        binding.btnVolverNotificaciones.setOnClickListener {

            requireActivity()
                .onBackPressedDispatcher
                .onBackPressed()
        }
    }

    // =====================================================
    // RECYCLER VIEW
    // =====================================================

    private fun configurarRecyclerView() {

        notificacionAdapter = NotificacionAdapter(emptyList()) { notificacionSeleccionada ->

            // Marcar individualmente como leída.
            if (!notificacionSeleccionada.leida) {

                viewLifecycleOwner.lifecycleScope.launch {

                    try {

                        NotificacionesRepository.marcarNotificacionLeida(
                            notificacionSeleccionada.idNotificacionDestinatario
                        )

                        cargarNotificacionesCuidador()

                    } catch (e: CancellationException) {

                        throw e

                    } catch (e: Exception) {

                        Log.e(
                            TAG,
                            "Error al marcar la notificación como leída",
                            e
                        )
                    }
                }
            }

            // Navegar al detalle.
            val bundle = Bundle().apply {

                putSerializable(
                    "notificacion",
                    notificacionSeleccionada
                )
            }

            val detalleFragment =
                DetalleNotificacionCuidadorFragment().apply {

                    arguments = bundle
                }

            val containerId =
                (view?.parent as? View)?.id
                    ?: com.example.molvigeryapp.R.id.fragmentContainer

            parentFragmentManager.beginTransaction()
                .replace(containerId, detalleFragment)
                .addToBackStack(null)
                .commit()
        }

        binding.recyclerNotificaciones.layoutManager =
            LinearLayoutManager(requireContext())

        binding.recyclerNotificaciones.adapter = notificacionAdapter
    }

    // =====================================================
    // BOTÓN MARCAR TODAS COMO LEÍDAS
    // =====================================================

    private fun configurarBotonMarcarTodasLeidas() {

        binding.btnMarcarTodasLeidas.setOnClickListener {

            marcarTodasComoLeidas()
        }
    }

    // =====================================================
    // MARCAR TODAS COMO LEÍDAS
    // =====================================================

    private fun marcarTodasComoLeidas() {

        if (marcandoTodas) return

        val pendientes = notificacionesActuales.filter {
            !it.leida
        }

        if (pendientes.isEmpty()) {

            Toast.makeText(
                requireContext(),
                "No tienes notificaciones pendientes",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        viewLifecycleOwner.lifecycleScope.launch {

            marcandoTodas = true

            binding.btnMarcarTodasLeidas.isEnabled = false

            binding.btnMarcarTodasLeidas.text = "Marcando..."

            var exitosas = 0
            var fallidas = 0

            try {

                Log.d(
                    TAG,
                    "INICIANDO MARCADO MASIVO: ${pendientes.size} notificaciones"
                )

                for (notificacion in pendientes) {

                    try {

                        NotificacionesRepository.marcarNotificacionLeida(
                            notificacion.idNotificacionDestinatario
                        )

                        exitosas++

                        Log.d(
                            TAG,
                            "Notificación marcada: ${notificacion.idNotificacionDestinatario}"
                        )

                    } catch (e: CancellationException) {

                        throw e

                    } catch (e: Exception) {

                        fallidas++

                        Log.e(
                            TAG,
                            "Error marcando notificación: ${notificacion.idNotificacionDestinatario}",
                            e
                        )
                    }
                }

                // Consultar nuevamente los datos reales del servidor.
                cargarNotificacionesCuidador()

                if (fallidas == 0) {

                    Toast.makeText(
                        requireContext(),
                        "$exitosas notificaciones marcadas como leídas",
                        Toast.LENGTH_SHORT
                    ).show()

                } else {

                    Toast.makeText(
                        requireContext(),
                        "Se marcaron $exitosas. Fallaron $fallidas",
                        Toast.LENGTH_LONG
                    ).show()
                }

                Log.d(
                    TAG,
                    "RESULTADO MARCADO MASIVO: Exitosas=$exitosas | Fallidas=$fallidas"
                )

            } catch (e: CancellationException) {

                throw e

            } catch (e: Exception) {

                Log.e(
                    TAG,
                    "Error general al marcar todas como leídas",
                    e
                )

                Toast.makeText(
                    requireContext(),
                    "No se pudieron actualizar las notificaciones",
                    Toast.LENGTH_SHORT
                ).show()

            } finally {

                marcandoTodas = false

                _binding?.let { binding ->

                    binding.btnMarcarTodasLeidas.isEnabled =
                        notificacionesActuales.any { !it.leida }

                    binding.btnMarcarTodasLeidas.text =
                        "Marcar todo como leído"
                }
            }
        }
    }

    // =====================================================
    // ACTUALIZACIÓN AUTOMÁTICA
    // =====================================================

    private fun iniciarActualizacionAutomatica() {

        viewLifecycleOwner.lifecycleScope.launch {

            viewLifecycleOwner.repeatOnLifecycle(
                Lifecycle.State.STARTED
            ) {

                cargarNotificacionesCuidador()

                while (isActive) {

                    delay(INTERVALO_ACTUALIZACION)

                    cargarNotificacionesCuidador()
                }
            }
        }
    }

    // =====================================================
    // CARGAR NOTIFICACIONES DEL CUIDADOR
    // =====================================================

    private suspend fun cargarNotificacionesCuidador() {

        // Evitar que la actualización automática interfiera
        // mientras se están marcando todas como leídas.
        if (marcandoTodas) return

        try {

            val contexto = context ?: return

            val preferencias = contexto.getSharedPreferences(
                "SESION",
                0
            )

            val idUsuario = preferencias.getInt(
                "ID_USUARIO",
                -1
            )

            if (idUsuario <= 0) {

                _binding?.txtCantidadNoLeidas?.visibility = View.GONE

                return
            }

            val listaFinal =
                NotificacionesRepository.obtenerNotificacionesUsuario(
                    idUsuario
                )

            if (!isAdded || _binding == null) return

            Log.d(
                TAG,
                "TOTAL QUE LLEGA AL ADAPTADOR: ${listaFinal.size}"
            )

            listaFinal.forEachIndexed { index, notificacion ->

                Log.d(
                    TAG,
                    "POSICION=$index | " +
                            "ID=${notificacion.idNotificacion} | " +
                            "TIPO=${notificacion.tipo} | " +
                            "TITULO=${notificacion.titulo} | " +
                            "LEIDA=${notificacion.leida}"
                )
            }

            // Guardar notificaciones actuales.
            notificacionesActuales = listaFinal

            // Actualizar RecyclerView.
            notificacionAdapter.actualizarLista(listaFinal)

            // Actualizar contador.
            actualizarContador(listaFinal)

            // Actualizar disponibilidad del botón.
            binding.btnMarcarTodasLeidas.isEnabled =
                listaFinal.any { !it.leida } && !marcandoTodas

        } catch (e: CancellationException) {

            throw e

        } catch (e: Exception) {

            Log.e(
                TAG,
                "Error cargando notificaciones",
                e
            )
        }
    }

    // =====================================================
    // ACTUALIZAR CONTADOR
    // =====================================================

    private fun actualizarContador(
        lista: List<Notificacion>
    ) {

        val cantidadNoLeidas = lista.count {
            !it.leida
        }

        if (cantidadNoLeidas > 0) {

            binding.txtCantidadNoLeidas.text =
                if (cantidadNoLeidas > 99) {
                    "99+"
                } else {
                    cantidadNoLeidas.toString()
                }

            binding.txtCantidadNoLeidas.visibility = View.VISIBLE

        } else {

            binding.txtCantidadNoLeidas.visibility = View.GONE
        }
    }

    // =====================================================
    // DESTRUIR VIEW BINDING
    // =====================================================

    override fun onDestroyView() {

        super.onDestroyView()

        _binding = null
    }
}