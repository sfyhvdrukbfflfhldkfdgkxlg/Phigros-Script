package io.github.phiscript.record;
public class CaptureVideo {
    private static boolean active;
    private static Object course;
    public static Object beginCourse(){return course=new Object();}
    public static void endCourse(Object token){if(token==course){course=null;finished();}}
    public static void playing(){if(!active){active=true;io.github.phiscript.capture.CourseEngineRegression.recordings++;}}
    public static void finished(){if(course==null)active=false;}
}
