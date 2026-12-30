package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
class RobokassaDemoTest{
    @Test fun cancelRejectAndWrongAmountNeverUnlock(){
        var paid=false
        val demo=RobokassaDemo({paid},{paid=true;true})
        for(outcome in listOf(RobokassaDemo.Outcome.CANCELLED,RobokassaDemo.Outcome.REJECTED)){
            assertTrue(demo.begin("1"));assertFalse(demo.complete("1",14900,outcome));assertFalse(demo.entitled)
        }
        assertTrue(demo.begin("2"));assertFalse(demo.complete("2",1,RobokassaDemo.Outcome.SUCCESS));assertFalse(paid)
    }
    @Test fun validOrderUnlocksAndRestoresWithoutDuplicate(){
        var paid=false;var writes=0
        val demo=RobokassaDemo({paid},{writes++;paid=true;true})
        assertTrue(demo.begin("one"));assertFalse(demo.begin("two"))
        assertFalse(demo.complete("wrong",14900,RobokassaDemo.Outcome.SUCCESS));assertFalse(paid)
        assertTrue(demo.complete("one",14900,RobokassaDemo.Outcome.SUCCESS));assertTrue(demo.entitled)
        assertFalse(demo.complete("one",14900,RobokassaDemo.Outcome.SUCCESS));assertFalse(demo.begin("two"));assertEquals(1,writes)
        assertTrue(RobokassaDemo({paid},{false}).restore())
    }
    @Test fun storageFailureDoesNotUnlock(){
        val demo=RobokassaDemo({false},{false})
        assertTrue(demo.begin("1"));assertFalse(demo.complete("1",14900,RobokassaDemo.Outcome.SUCCESS));assertFalse(demo.restore())
    }
}
