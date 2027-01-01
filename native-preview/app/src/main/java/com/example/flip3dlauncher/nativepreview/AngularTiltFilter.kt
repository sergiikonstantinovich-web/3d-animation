package com.example.flip3dlauncher.nativepreview

import kotlin.math.*

/** Fantasy-only orientation delta. Pitch uses the Z axis, so ordinary upright
 * handset tilt responds without needing a 90-degree gravity-axis change. */
internal class AngularTiltFilter {
    private var samples=0
    private var sumX=0f;private var sumY=0f;private var sumZ=0f
    private var baseRoll=0f;private var basePitch=0f
    private var ready=false
    var x=0f;private set
    var y=0f;private set
    /** Separate signed pitch response for the eclipse only; full red at +45 degrees. */
    var moon=0f;private set
    fun reset(){samples=0;sumX=0f;sumY=0f;sumZ=0f;baseRoll=0f;basePitch=0f;ready=false;x=0f;y=0f;moon=0f}
    /** Copy the calibrated orientation between gallery and applied desktop. */
    fun neutralPose():FloatArray?=if(samples>0)floatArrayOf(sumX,sumY,sumZ) else null
    fun seed(pose:FloatArray){
        if(pose.size!=3||pose.any{!it.isFinite()})return
        val norm=sqrt(pose[0]*pose[0]+pose[1]*pose[1]+pose[2]*pose[2]);if(norm<.5f||!norm.isFinite())return
        reset();sumX=pose[0]/norm;sumY=pose[1]/norm;sumZ=pose[2]/norm;samples=4
        baseRoll=roll(sumX,sumY,sumZ);basePitch=pitch(sumY,sumZ);ready=true
    }
    private fun roll(x:Float,y:Float,z:Float)=atan2(x,sqrt(y*y+z*z))
    private fun pitch(y:Float,z:Float)=atan2(z,y)
    private fun response(delta:Float):Float{
        val radians=atan2(sin(delta),cos(delta))
        val degrees=radians*180f/PI.toFloat()
        return sign(degrees)*((abs(degrees)-1.5f)/(16f-1.5f)).coerceIn(0f,1f)
    }
    fun sample(gx:Float,gy:Float,gz:Float,trackMoon:Boolean=true):Boolean{
        if(!gx.isFinite()||!gy.isFinite()||!gz.isFinite())return false
        val norm=sqrt(gx*gx+gy*gy+gz*gz)
        if(!norm.isFinite()||norm<.5f)return false
        val nx=gx/norm;val ny=gy/norm;val nz=gz/norm
        if(!ready){
            sumX+=nx;sumY+=ny;sumZ+=nz;samples++
            if(samples>=4){baseRoll=roll(sumX,sumY,sumZ);basePitch=pitch(sumY,sumZ);ready=true}
            return false
        }
        val dx=response(roll(nx,ny,nz)-baseRoll)
        val pitchDelta=pitch(ny,nz)-basePitch
        val dy=response(pitchDelta)
        val oldX=x;val oldY=y;val oldMoon=moon
        val pitchDegrees=atan2(sin(pitchDelta),cos(pitchDelta))*180f/PI.toFloat()
        val moonTarget=if(trackMoon)((pitchDegrees-1.5f)/(45f-1.5f)).coerceIn(0f,1f) else 0f
        x+=(dx-x)*.26f;y+=(dy-y)*.26f
        moon+=(moonTarget-moon)*.26f
        if(moon<.001f&&moonTarget==0f)moon=0f
        if(abs(x)<.001f&&dx==0f)x=0f
        if(abs(y)<.001f&&dy==0f)y=0f
        return abs(x-oldX)+abs(y-oldY)+(if(trackMoon)abs(moon-oldMoon) else 0f)>.001f
    }
}
