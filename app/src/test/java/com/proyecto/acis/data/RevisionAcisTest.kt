package com.proyecto.acis.data
import com.proyecto.acis.data.remote.*
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.File
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.ui.OrdenesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.*
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class RevisionAcisTest {
    @get:Rule val archivos = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    @Before fun preparar() { Dispatchers.setMain(dispatcher) }
    @After fun limpiar() { Dispatchers.resetMain() }
    private fun errorHttp(codigo:Int) = HttpException(Response.error<Any>(codigo, "prueba".toResponseBody()))
    private fun carga(rol:Perfil) = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val user = when(rol){ Perfil.TECNICO -> f.tecnico; Perfil.CLIENTE -> f.cliente; else -> f.planificador }
        val auth = mock(AuthApi::class.java)
        if(rol!=Perfil.PLANIFICADOR) doThrow(errorHttp(403)).`when`(auth).usuarios("Bearer prueba")
        else `when`(auth.usuarios("Bearer prueba")).thenReturn(emptyList())
        val remoto = mock(OrdenesRemotoRepository::class.java)
        `when`(remoto.listar("prueba")).thenReturn(emptyList())
        val sesion = SesionActual().apply { actualizar(user, "prueba") }
        val vm = OrdenesViewModel(f.repository, sesion, UsuariosRemotoRepository(auth), remoto)
        advanceUntilIdle()
        assertEquals("Listado remoto de $rol, en cache quedan ${vm.ordenes.value.size}, error visible ${vm.errorGeneral}",1,mockingDetails(remoto).invocations.count { it.method.name=="listar" })
    }
    @Test fun listadoTecnico() = carga(Perfil.TECNICO)
    @Test fun listadoCliente() = carga(Perfil.CLIENTE)
    @Test fun listadoPlanificador() = carga(Perfil.PLANIFICADOR)
    @Test fun rechazoDelInformeNoDeberiaDejarUnaConformidadFicticia() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val remoto = mock(OrdenesRemotoRepository::class.java)
        val sesion = SesionActual().apply { actualizar(f.tecnico, "prueba") }
        val vm = OrdenesViewModel(f.repository, sesion, ordenesRemotas=remoto)
        advanceUntilIdle()
        f.repository.aceptar(f.orden.id)
        f.repository.iniciarVisita(f.orden.id,null)
        doThrow(errorHttp(503)).`when`(remoto).enviarInforme("prueba",f.orden.id,"Motor","Limpieza","")
        vm.finalizarVisita(f.orden.id,"Motor","Limpieza","")
        advanceUntilIdle()
        val enCola = mockingDetails(f.db).invocations.count { it.method.name=="encolarOperacion" }
        assertTrue("Tras HTTP 503: estado ${vm.ordenes.value.single().estado}, en cola $enCola", vm.ordenes.value.single().estado==EstadoOt.EN_VISITA || enCola>0)
    }

    private fun syncInerte(): OfflineSyncCoordinator {
        val sync = mock(OfflineSyncCoordinator::class.java)
        doReturn(kotlinx.coroutines.flow.MutableSharedFlow<OperacionSincronizada>()).`when`(sync).operacionesSincronizadas
        doReturn(kotlinx.coroutines.flow.MutableSharedFlow<OperacionPendienteAtencion>()).`when`(sync).operacionesPendientesAtencion
        return sync
    }
    private fun coordinador(f:OrdenesFixture, remoto:OrdenesRemotoRepository, sesion:SesionActual): OfflineSyncCoordinator {
        val contexto=mock(Context::class.java)
        val red=mock(ConnectivityManager::class.java)
        val network=mock(Network::class.java)
        val capacidades=mock(NetworkCapabilities::class.java)
        `when`(contexto.applicationContext).thenReturn(contexto)
        `when`(contexto.getSystemService(Context.CONNECTIVITY_SERVICE)).thenReturn(red)
        `when`(red.activeNetwork).thenReturn(network)
        `when`(red.getNetworkCapabilities(network)).thenReturn(capacidades)
        `when`(capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)).thenReturn(true)
        `when`(capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)).thenReturn(true)
        return OfflineSyncCoordinator(contexto,f.repository,remoto,sesion)
    }
    private fun remota(f:OrdenesFixture,estado:String)=OrdenApiDto(f.orden.id,f.cliente.correo,"Local","Equipo","Tarea","20/12/2026 10:00","CORRECTIVA","ALTA",estado,tecnicosEquipo=listOf(f.tecnico.correo,"segundo@example.org"))
    @Test fun laVisitaDeUnTecnicoNoSeDebeEnviarConLaCuentaDelOtro() = runTest(dispatcher) {
        val f=OrdenesFixture(archivos.root,dispatcher)
        val remoto=mock(OrdenesRemotoRepository::class.java)
        val sesion=SesionActual().apply { actualizar(f.tecnico,"uno") }
        val sync=coordinador(f,remoto,sesion)
        val vm=OrdenesViewModel(f.repository,sesion,ordenesRemotas=remoto,sincronizadorOffline=syncInerte())
        advanceUntilIdle()
        val pendientes=mutableListOf<OperacionPendiente>()
        doAnswer { llamada ->
            pendientes.add(OperacionPendiente(1L,llamada.getArgument(0),llamada.getArgument(1),llamada.getArgument(2)))
            1L
        }.`when`(f.db).encolarOperacion(cualquierValor(String::class.java),cualquierValor(TipoOperacionSync::class.java),cualquierValor(String::class.java))
        `when`(f.db.leerOperacionesPendientes()).thenReturn(pendientes)
        vm.iniciarVisita(f.orden.id,"-36.8")
        advanceUntilIdle()
        assertEquals(1,pendientes.size)
        assertEquals(f.tecnico.correo,vm.ordenes.value.single().checkInPor)
        sesion.actualizar(null)
        sesion.actualizar(Usuario("segundo@example.org","Segundo",Perfil.TECNICO),"dos")
        `when`(remoto.buscar("dos",f.orden.id)).thenReturn(remota(f,"ACEPTADA"),remota(f,"EN_VISITA"))
        `when`(remoto.checkIn("dos",f.orden.id,"-36.8")).thenReturn(IntervencionApiResponse(f.orden.id))
        sync.sincronizarAntesDeRefrescar()
        assertEquals("Envios del check-in del primero con sesion del segundo",0,mockingDetails(remoto).invocations.count { it.method.name=="checkIn" && it.arguments[0]=="dos" })
    }
    @Test fun reemplazarFotoSinRedNoDebeBloquearOtraOt() = runTest(dispatcher) {
        val f=OrdenesFixture(archivos.root,dispatcher)
        val remoto=mock(OrdenesRemotoRepository::class.java)
        val sesion=SesionActual().apply { actualizar(f.tecnico,"uno") }
        val sync=coordinador(f,remoto,sesion)
        val vm=OrdenesViewModel(f.repository,sesion,ordenesRemotas=remoto,sincronizadorOffline=syncInerte())
        advanceUntilIdle()
        f.repository.aceptar(f.orden.id)
        f.repository.iniciarVisita(f.orden.id,null)
        val pendientes=mutableListOf<OperacionPendiente>()
        doAnswer { llamada ->
            val id=pendientes.size.toLong()+1L
            pendientes.add(OperacionPendiente(id,llamada.getArgument(0),llamada.getArgument(1),llamada.getArgument(2)))
            id
        }.`when`(f.db).encolarOperacion(cualquierValor(String::class.java),cualquierValor(TipoOperacionSync::class.java),cualquierValor(String::class.java))
        `when`(f.db.leerOperacionesPendientes()).thenReturn(pendientes)
        val carpeta=File(archivos.root,"evidencias").apply { mkdirs() }
        doAnswer { throw java.io.IOException("sin red") }.`when`(remoto).subirFoto(cualquierValor(String::class.java),cualquierValor(String::class.java),cualquierValor(File::class.java))
        for(nombre in listOf("antes.jpg","ahora.jpg")){
            File(carpeta,nombre).writeText("ejemplo")
            vm.guardarFoto(f.orden.id,nombre){assertTrue(it)}
            advanceUntilIdle()
        }
        assertEquals(2,pendientes.size)
        pendientes.add(OperacionPendiente(3,"OT-2000",TipoOperacionSync.CHECK_IN,"""{"autor":"tecnico@acis.cl"}"""))
        reset(remoto)
        `when`(remoto.buscar("uno",f.orden.id)).thenReturn(remota(f,"EN_VISITA"))
        `when`(remoto.buscar("uno","OT-2000")).thenReturn(remota(f,"EN_VISITA").copy(codigoOt="OT-2000"))
        doAnswer { IntervencionApiResponse(f.orden.id) }.`when`(remoto).subirFoto(cualquierValor(String::class.java),cualquierValor(String::class.java),cualquierValor(File::class.java))
        sync.sincronizarAntesDeRefrescar()
        assertTrue("Primera foto existe ${File(carpeta,"antes.jpg").exists()}, llamadas ${mockingDetails(remoto).invocations.map { it.method.name+it.arguments[1] }}",mockingDetails(remoto).invocations.any { it.method.name=="buscar" && it.arguments[1]=="OT-2000" })
    }
}
